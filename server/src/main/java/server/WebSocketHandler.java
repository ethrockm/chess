package server;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonObject;
import dataaccess.AuthDAO;
import dataaccess.DataAccessException;
import dataaccess.GameDAO;
import io.javalin.websocket.WsCloseContext;
import io.javalin.websocket.WsConfig;
import io.javalin.websocket.WsContext;
import io.javalin.websocket.WsMessageContext;
import model.AuthData;
import model.GameData;
import service.GameService;
import websocket.commands.MakeMoveCommand;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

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

    public void configure(WsConfig ws) {
        ws.onMessage(this::handleMessage);
        ws.onClose(this::removeSessionFromAllGames);
        ws.onError(this::removeSessionFromAllGames);
    }

    public AuthData authenticate(String authToken) throws DataAccessException {
        AuthData auth = authDAO.getAuth(authToken);
        if(auth == null) {
            throw new IllegalArgumentException("Error: unauthorized");
        }
        return auth;
    }

    private GameData getGame(Integer gameID) throws DataAccessException {
        if(gameID == null) {
            throw new IllegalArgumentException("Error: missing game ID");
        }
        GameData game = gameDAO.getGame(gameID);
        if(game == null) {
            throw new IllegalArgumentException("Error: game does not exist");
        }
        return game;
    }

    // Handlers
    private void handleMessage(WsMessageContext ctx) {
        try {
            UserGameCommand command = gson.fromJson(ctx.message(), UserGameCommand.class);
            if(command == null || command.getCommandType() == null){
                sendError(ctx, "Error: invalid command payload");
                return;
            }
            switch(command.getCommandType()){
                case CONNECT -> handleConnect(ctx, command);
                case MAKE_MOVE -> handleMakeMMove(ctx, (MakeMoveCommand) command);
                case LEAVE -> handleLeave(ctx, command);
                case RESIGN -> handleResign(ctx, command);
            }
        } catch (Exception e) {
            sendError(ctx, "Error: " + e.getMessage());
        }
    }

    private void handleResign(WsMessageContext ctx, UserGameCommand command) {
    }

    private void handleLeave(WsMessageContext ctx, UserGameCommand command) throws Exception{
        AuthData auth = authenticate(command.getAuthToken());
        GameData game = getGame(command.getGameID());

        removeSession(command.getGameID(), ctx);

        String username = auth.username();
        String newWhite = username.equals(game.whiteUsername()) ? null : game.whiteUsername();
        String newBlack = username.equals(game.blackUsername()) ? null : game.blackUsername();

        if(newWhite != game.whiteUsername() || newBlack != game.blackUsername()) {
            GameData updated = new GameData(game.GameID(), newWhite, newBlack, game.gameName(), game.game());
            gameDAO.updateGame(updated);
        }

        broadcastToGame(command.getGameID(), new NotificationMessage(username + "Left the game."), ctx);
    }

    private void handleMakeMMove(WsMessageContext ctx, MakeMoveCommand command) {
    }

    private void handleConnect(WsMessageContext ctx, UserGameCommand command) throws Exception{
        AuthData auth = authenticate(command.getAuthToken());
        GameData game = getGame(command.getGameID());

        addSession(command.getGameID(), ctx);

        sendToSession(ctx, new LoadGameMessage(game.game()));

        String username = auth.username();
        String roleText;
        if(username.equals(game.whiteUsername())) {
            roleText = "White";
        } else if (username.equals(game.blackUsername())) {
            roleText = "Black";
        } else {
            roleText = "an observer";
        }

        String msg = String.format("%s joined the game as %s.",username, roleText);
        broadcastToGame(command.getGameID(), new NotificationMessage(msg), ctx);
    }

    // Helpers
    public void sendError(WsContext ctx, String errorMessage) {
        sendToSession(ctx, new ErrorMessage(errorMessage));
    }

    public void sendToSession(WsContext ctx, ServerMessage message) {
        if(ctx.session.isOpen()){
            try {
                ctx.send(gson.toJson(message));
            } catch (Exception e) {
                // Do I need to add something here?
            }
        }
    }

    public void broadcastToGame(int gameID, ServerMessage message, WsContext excludeCtx) {
        Set<WsContext> sessions = gameSessions.get(gameID);
        if(sessions == null){
            return;
        }
        String json = gson.toJson(message);
        for(WsContext session : sessions) {
            if(session.session.isOpen() && (excludeCtx == null || !session.equals(excludeCtx))) {
                try {
                    session.send(json);
                } catch (Exception e) {
                    // I don't think I need anything here
                }
            }
        }
    }

    private void addSession(int gameID, WsContext ctx){
        gameSessions.computeIfAbsent(gameID, k -> ConcurrentHashMap.newKeySet()).add(ctx);
    }

    private void removeSession(int gameID, WsContext ctx) {
        Set<WsContext> sessions = gameSessions.get(gameID);
        if(sessions != null){
            sessions.remove(ctx);
            if(sessions.isEmpty()){
                gameSessions.remove(gameID);
            }
        }
    }

    private void removeSessionFromAllGames(WsContext ctx) {
        for(Map.Entry<Integer, Set<WsContext>> entry : gameSessions.entrySet()){
            entry.getValue().remove(ctx);
        }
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

}
