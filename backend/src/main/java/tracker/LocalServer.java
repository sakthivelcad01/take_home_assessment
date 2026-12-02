package tracker;

import com.amazonaws.services.lambda.runtime.events.APIGatewayProxyRequestEvent;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

// Let the app run on a laptop by passing browser requests to the same handler used on AWS.
public class LocalServer {
    public static void main(String[] args) throws Exception {
        var handler=new Handler(new DynamoStore(true));
        // Listen on port 8081 unless a different port was set with -Dtracker.port.
        int port = Integer.getInteger("tracker.port", 8081);
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",port),0);
        server.createContext("/", exchange->{
            try {
                // A browser may ask which requests are allowed. Answer that check before doing any work on entries.
                var headers=exchange.getResponseHeaders();
                headers.set("Access-Control-Allow-Origin","http://localhost:4200");
                headers.set("Access-Control-Allow-Methods","GET, POST, PUT, DELETE, OPTIONS");
                headers.set("Access-Control-Allow-Headers","Content-Type");
                if("OPTIONS".equals(exchange.getRequestMethod())){exchange.sendResponseHeaders(204,-1);return;}
                var uri=exchange.getRequestURI();
                // Split the URL filters first, then decode them. This keeps an encoded & inside its value.
                var query=new HashMap<String,String>();
                if(uri.getRawQuery()!=null) for(String pair:uri.getRawQuery().split("&")){
                    var parts=pair.split("=",2);
                    if(parts.length==2) query.put(URLDecoder.decode(parts[0],StandardCharsets.UTF_8),URLDecoder.decode(parts[1],StandardCharsets.UTF_8));
                }
                // Give the handler the URL path, the action (such as GET), the filters and the submitted data.
                var req=new APIGatewayProxyRequestEvent().withPath(uri.getPath()).withHttpMethod(exchange.getRequestMethod())
                    .withQueryStringParameters(query).withBody(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
                var res=handler.handleRequest(req,null);
                headers.set("Content-Type","application/json");
                // Count bytes when sending text. Use -1 when the response has no body.
                var body=res.getBody().getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(res.getStatusCode(),body.length==0?-1:body.length);
                if(body.length>0) exchange.getResponseBody().write(body);
            } finally {exchange.close();}
        });
        server.start();
        System.out.println("Tracker listening at http://127.0.0.1:" + port);
    }
}

