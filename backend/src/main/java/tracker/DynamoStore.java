package tracker;

import java.net.URI;
import java.util.*;
import software.amazon.awssdk.auth.credentials.*;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.*;
import software.amazon.awssdk.services.dynamodb.model.*;

// Read and save production entries in DynamoDB.
class DynamoStore implements Store {
    static final String TABLE="Entries", INDEX="ByEntryId";
    final DynamoDbClient db;
    // On a laptop, connect to DynamoDB Local with test credentials. On AWS, let the SDK find the connection settings.
    DynamoStore(boolean local) {
        var builder=DynamoDbClient.builder();
        if(local) builder.endpointOverride(URI.create("http://localhost:8000")).region(Region.US_EAST_1)
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create("test","test")));
        db=builder.build();
    }
    // DynamoDB labels text with S and numbers with N. It expects both values as strings.
    static AttributeValue s(String v){return AttributeValue.fromS(v);}
    static AttributeValue n(int v){return AttributeValue.fromN(Integer.toString(v));}
    // Group entries by machine and date. Within that group, the hour identifies one entry.
    static Map<String,AttributeValue> key(Entry e){
        return Map.of("machineDate",s(e.machineId()+"#"+e.shiftDate()),"hour",n(e.hour()));
    }
    // Save the entry ID too. The app uses it later to find the row for editing or deletion.
    static Map<String,AttributeValue> item(Entry e){
        var m=new HashMap<>(key(e));
        m.put("entryId",s(e.entryId())); m.put("machineId",s(e.machineId())); m.put("shiftDate",s(e.shiftDate()));
        m.put("producedQty",n(e.producedQty())); m.put("rejectedQty",n(e.rejectedQty())); return m;
    }
    // Turn a DynamoDB row into an entry the browser can display.
    static Entry read(Map<String,AttributeValue> m){
        return new Entry(m.get("entryId").s(),m.get("machineId").s(),m.get("shiftDate").s(),
            Integer.parseInt(m.get("hour").n()),Integer.parseInt(m.get("producedQty").n()),Integer.parseInt(m.get("rejectedQty").n()));
    }
    // Get one machine's entries for the day, from the earliest hour to the latest.
    public List<Entry> list(String machine,String date){
        return db.query(q->q.tableName(TABLE).consistentRead(true).keyConditionExpression("machineDate = :k")
            .expressionAttributeValues(Map.of(":k",s(machine+"#"+date)))).items().stream().map(DynamoStore::read).toList();
    }
    // Looking up an ID can briefly give an old location. Check which entry is there now.
    private Entry find(String id){
        var rows=db.query(q->q.tableName(TABLE).indexName(INDEX).keyConditionExpression("entryId = :id")
            .expressionAttributeValues(Map.of(":id",s(id)))).items();
        for(var row:rows){
            var current=db.getItem(r->r.tableName(TABLE).key(key(read(row))).consistentRead(true)).item();
            if(s(id).equals(current.get("entryId"))) return read(current);
        }
        throw new Problem(404,"Entry not found.");
    }
    // If two people add the same machine, date and hour at once, only the first save succeeds.
    public void create(Entry e){
        try {db.putItem(r->r.tableName(TABLE).item(item(e)).conditionExpression("attribute_not_exists(machineDate)"));}
        catch(ConditionalCheckFailedException ex){throw Problem.duplicate();}
    }
    public void replace(Entry e){
        var old=find(e.entryId());
        var values=Map.of(":id",s(e.entryId()));
        // Before changing the counts, check that this row still has the ID the user edited.
        if(key(old).equals(key(e))){
            try {db.putItem(r->r.tableName(TABLE).item(item(e)).conditionExpression("entryId = :id").expressionAttributeValues(values));}
            catch(ConditionalCheckFailedException ex){throw new Problem(409,"Entry moved or deleted. Refresh and retry.");}
            return;
        }
        // Moving an entry takes two steps: remove the old row and add the new one. Both must succeed together.
        var remove=TransactWriteItem.builder().delete(d->d.tableName(TABLE).key(key(old)).conditionExpression("entryId = :id").expressionAttributeValues(values)).build();
        var insert=TransactWriteItem.builder().put(p->p.tableName(TABLE).item(item(e)).conditionExpression("attribute_not_exists(machineDate)")).build();
        try {db.transactWriteItems(r->r.transactItems(remove,insert));}
        // If the old row changed or the new hour is taken, cancel the move. Pass other errors to the handler.
        catch(TransactionCanceledException ex){
            if(ex.cancellationReasons().stream().anyMatch(reason->"ConditionalCheckFailed".equals(reason.code())))
                throw new Problem(409,"Destination occupied or source changed. Refresh and retry.");
            throw ex;
        }
    }
    // Someone may have reused this hour. Delete the row only if its ID still matches.
    public void delete(String id){
        var old=find(id);
        try {db.deleteItem(r->r.tableName(TABLE).key(key(old)).conditionExpression("entryId = :id").expressionAttributeValues(Map.of(":id",s(id))));}
        catch(ConditionalCheckFailedException ex){throw new Problem(404,"Entry no longer at this hour.");}
    }
}
