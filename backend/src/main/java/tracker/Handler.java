package tracker;

import com.amazonaws.services.lambda.runtime.*;
import com.amazonaws.services.lambda.runtime.events.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.*;
import java.util.*;

// The local Java server and AWS Lambda both send requests here.
public class Handler implements RequestHandler<APIGatewayProxyRequestEvent,APIGatewayProxyResponseEvent> {
    private final EntryService service;
    // Hours and counts must be whole numbers. Reject extra data after the JSON too.
    private final ObjectMapper json=new ObjectMapper().disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    // AWS uses the first constructor. The local server uses the second to supply its local database.
    public Handler(){this(new DynamoStore(false));}
    Handler(Store store){service=new EntryService(store);}
    // Send the result back as JSON. A successful delete needs only a status code.
    private APIGatewayProxyResponseEvent response(int status,Object data){
        try {
            return new APIGatewayProxyResponseEvent().withStatusCode(status)
                .withHeaders(Map.of("Content-Type","application/json")).withBody(data==null?"":json.writeValueAsString(data));
        } catch(JsonProcessingException e){throw new IllegalStateException(e);}
    }
    public APIGatewayProxyResponseEvent handleRequest(APIGatewayProxyRequestEvent req,Context context){
        try {
            String path=req.getPath(), method=req.getHttpMethod();
            // GET reads the machine and date from the URL. POST reads the new entry from the request body.
            if("/entries".equals(path)){
                if("GET".equals(method)){
                    var q=Optional.ofNullable(req.getQueryStringParameters()).orElse(Map.of());
                    return response(200,service.list(q.get("machineId"),q.get("date")));
                }
                if("POST".equals(method)) return response(201,service.save(null,input(req)));
            } else if(path!=null && path.matches("/entries/[^/]+")){
                // For edits and deletes, the last part of the URL tells us which entry to change.
                String id=path.substring("/entries/".length());
                if("PUT".equals(method)) return response(200,service.save(id,input(req)));
                if("DELETE".equals(method)){service.delete(id);return response(204,null);}
            }
            return response(404,Map.of("message","Unknown route."));
        } catch(Problem p){return response(p.status,Map.of("message",p.getMessage()));}
        // Tell the browser when the input is invalid. Write unexpected error details to the server log.
        catch(JsonProcessingException e){return response(400,Map.of("message","Invalid entry JSON or field type."));}
        catch(RuntimeException e){e.printStackTrace();return response(500,Map.of("message","Storage request failed. Check server logs."));}
    }
    // Turn the JSON sent by the form into Java fields the service can check.
    private Input input(APIGatewayProxyRequestEvent req) throws JsonProcessingException {
        if(req.getBody()==null) throw new Problem(400,"Missing request body.");
        return json.readValue(req.getBody(),Input.class);
    }
}
