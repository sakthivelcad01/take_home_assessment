package tracker;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EntryServiceTest {
    // Store test entries in memory so these tests can run without starting DynamoDB.
    private final Map<String,Entry> rows=new HashMap<>();
    private final EntryService service=new EntryService(new Store(){
        public void create(Entry e){
            // Use machine, date and hour as the key. A second save for that key keeps the first entry.
            String slot=e.machineId()+"/"+e.shiftDate()+"/"+e.hour();
            if(rows.putIfAbsent(slot,e)!=null) throw Problem.duplicate();
        }
        public List<Entry> list(String m,String d){throw new UnsupportedOperationException();}
        public void replace(Entry e){throw new UnsupportedOperationException();}
        public void delete(String id){throw new UnsupportedOperationException();}
    });
    // Start each test with 500 produced at 10:00 on the same date.
    Input input(String machine,int rejected){return new Input(machine,"2026-12-01",10,500,rejected);}
    // Rejecting 501 items when only 500 were produced must leave the store empty.
    @Test void rejectsExcessWaste(){
        assertEquals(400,assertThrows(Problem.class,()->service.save(null,input("IMM-01",501))).status);
        assertTrue(rows.isEmpty());
    }
    // Only IMM-01 through IMM-03 are valid, so IMM-04 should fail.
    @Test void rejectsUnknownMachine(){
        assertEquals(400,assertThrows(Problem.class,()->service.save(null,input("IMM-04",1))).status);
    }
    // The same machine cannot record an hour twice. A different machine can record that hour.
    @Test void duplicateSlotPreservesOriginal(){
        Entry first=service.save(null,input("IMM-01",12));
        assertEquals(409,assertThrows(Problem.class,()->service.save(null,input("IMM-01",0))).status);
        assertIterableEquals(List.of(first),rows.values());
        assertDoesNotThrow(()->service.save(null,input("IMM-02",0)));
    }
}
