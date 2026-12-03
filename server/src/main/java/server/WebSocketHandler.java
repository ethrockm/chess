package server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonObject;
import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsConfig;
import io.javalin.websocket.WsContext;
import io.javalin.websocket.WsMessageContext;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class WebSocketHandler {
    private final AuthDAO authDAO;
    private final GameDAO gameDAO;
    private final Gson gson;

    private final Map<Integer, Set<WsContext>> gameSessions = new ConcurrentHashMap<>();
    
    public WebSocketHandler(AuthDAO authDAO, GameDAO gameDAO) {
        this.authDAO = authDAO;
        this.gameDAO = gameDAO;
        this.gson = createCommandGson();
    }

    private Gson createCommandGson() {
        GsonBuilder builder = new GsonBuilder();
        JsonDeserializer<UserGameCommand> deserializer = (json, typeOfT, context) -> {
            JsonObject obj = json.getAsJsonObject();
            String typeStr = obj.has("commandType") ? obj.get("commandType").getAsString() : null;
            if(typeStr == null){
                return null;
            }
            UserGameCommand.CommandType type = UserGameCommand.CommandType.valueOf(typeStr);
            if(type == UserGameCommand.CommandType.MAKE_MOVE) {
                return context.deserialize(json, MakeMoveCommand.class);
            }
            return context.deserialize(json, UserGameCommand.class);
        };
        builder.registerTypeAdapter(UserGameCommand.class, deserializer);
        return builder.create();
    }

    public void configure(WsConfig ws) {
        ws.onMessage(this::handleMessage);
        ws.onClose(this::removeSessionFromAllGames);
        ws.onError(this::removeSessionFromAllGames);
    }

    private void removeSessionFromAllGames(WsContext ctx) {
        for(Map.Entry<Integer, Set<WsContext>> entry : gameSessions.entrySet()) {
            entry.getValue().remove(ctx);
        }
    }

    private void handleMessage(WsMessageContext ctx) {
    }
}
