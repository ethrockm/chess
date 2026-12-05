package server;

import chess.ChessGame;
import chess.ChessMove;
import chess.ChessPosition;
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

import java.util.*;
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
        ws.onConnect(WsContext::enableAutomaticPings);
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
                case MAKE_MOVE -> handleMakeMove(ctx, (MakeMoveCommand) command);
                case LEAVE -> handleLeave(ctx, command);
                case RESIGN -> handleResign(ctx, command);
            }
        } catch (Exception e) {
            sendError(ctx, "Error: " + e.getMessage());
        }
    }

    private void handleResign(WsMessageContext ctx, UserGameCommand command) throws Exception {
        AuthData auth = authenticate(command.getAuthToken());
        GameData game = getGame(command.getGameID());
        ChessGame chessGame = game.game();
        String username = auth.username();

        if (chessGame == null){
            throw new IllegalArgumentException("Error: game missing");
        }
        if(Objects.equals(username, game.whiteUsername()) || Objects.equals(username, game.blackUsername())){
            if(!chessGame.isGameOver()){
                chessGame.setGameOver(true);
                gameDAO.updateGame(game);
                broadcastToGame(command.getGameID(), new NotificationMessage(username + " resigned"), null);
            } else {
                throw new IllegalArgumentException("Error: game is already over");
            }
        } else {
            throw new IllegalArgumentException("Error: observer cannot resign");
        }

    }

    private void handleLeave(WsMessageContext ctx, UserGameCommand command) throws Exception{
        AuthData auth = authenticate(command.getAuthToken());
        GameData game = getGame(command.getGameID());

        removeSession(command.getGameID(), ctx);

        String username = auth.username();
        String newWhite = username.equals(game.whiteUsername()) ? null : game.whiteUsername();
        String newBlack = username.equals(game.blackUsername()) ? null : game.blackUsername();

        if(!Objects.equals(newWhite, game.whiteUsername()) || !Objects.equals(newBlack, game.blackUsername())) {
            GameData updated = new GameData(game.GameID(), newWhite, newBlack, game.gameName(), game.game());
            gameDAO.updateGame(updated);
        }

        broadcastToGame(command.getGameID(), new NotificationMessage(username + " Left the game."), ctx);
    }

    private void handleMakeMove(WsMessageContext ctx, MakeMoveCommand command) throws Exception{
        AuthData auth = authenticate(command.getAuthToken());
        GameData game = getGame(command.getGameID());
        ChessGame chessGame = game.game();

        if(chessGame == null){
            throw new IllegalArgumentException("Error: game missing");
        }
        if(chessGame.isGameOver()){
            throw new IllegalArgumentException("Error: game is over");
        }

        String username = auth.username();
        ChessGame.TeamColor playerColor;
        if(username.equals(game.whiteUsername())){
            playerColor = ChessGame.TeamColor.WHITE;
        } else if(username.equals(game.blackUsername())){
            playerColor = ChessGame.TeamColor.BLACK;
        } else {
            throw new IllegalArgumentException("Error: observers cannot make moves");
        }

        if(chessGame.getTeamTurn() != playerColor) {
            throw new IllegalArgumentException("Error: it is not your turn");
        }

        ChessMove move = command.getMove();
        if (move == null || move.getStartPosition() == null || move.getEndPosition() == null) {
            throw new IllegalArgumentException("Error: invalid move");
        }

        Collection<ChessMove> validMoves = chessGame.validMoves(move.getStartPosition());
        if (validMoves == null || !validMoves.contains(move)) {
            throw new IllegalArgumentException("Error: illegal move");
        }

        chessGame.makeMove(move);

        ChessGame.TeamColor opponentColor = (playerColor == ChessGame.TeamColor.WHITE) ? ChessGame.TeamColor.BLACK : ChessGame.TeamColor.WHITE;
        String opponentName = (opponentColor == ChessGame.TeamColor.WHITE) ? game.whiteUsername() : game.blackUsername();

        boolean isCheckmate = chessGame.isInCheckmate(opponentColor);
        boolean isStalemate = chessGame.isInStalemate(opponentColor);
        boolean isCheck = !isCheckmate && chessGame.isInCheck(opponentColor);

        if(isCheckmate || isStalemate){
            chessGame.setGameOver(true);
        }

        gameDAO.updateGame(game);

        broadcastToGame(command.getGameID(), new LoadGameMessage(game.game()), null);

        String moveD = formatMove(username, move);
        broadcastToGame(command.getGameID(), new NotificationMessage(moveD), ctx);

        if(isCheckmate) {
            String victim = (opponentName != null) ? opponentName : opponentColor.toString();
            broadcastToGame(command.getGameID(), new NotificationMessage(victim + " is in checkmate. " + username + " wins!"), null);
        } else if (isStalemate) {
            broadcastToGame(command.getGameID(), new NotificationMessage("Game ended in stalemate."), null);
        } else if (isCheck) {
            String victim = (opponentName != null) ? opponentName : opponentColor.toString();
            broadcastToGame(command.getGameID(), new NotificationMessage(victim + " is in check."), null);
        }
    }

    private String formatMove(String username, ChessMove move){
        String start = algebraic(move.getStartPosition());
        String end = algebraic(move.getEndPosition());
        String promo = (move.getPromotionPiece() != null) ? " (promoting to " + move.getPromotionPiece().name().toLowerCase() + ")" : "";
        return username + " moved from " + start + " to " + end + promo + ".";
    }

    private String algebraic(ChessPosition pos){
        char file = (char) ('a' + pos.getColumn() -1);
        return "" + file + pos.getRow();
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
            } catch (Throwable t) {
                t.printStackTrace();
                if (t instanceof Exception e){
                    sendError(ctx, "Error: " + e.getMessage());
                }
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
        if (ctx == null){
            return;
        }
        for(Integer gameID : new ArrayList<>(gameSessions.keySet())) {
            removeSession(gameID, ctx);
        }
    }

    private Gson createCommandGson() {
        GsonBuilder builder = new GsonBuilder();
        JsonDeserializer<UserGameCommand> deserializer = (json, typeOfT, context) -> {
            JsonObject obj = json.getAsJsonObject();
            String typeStr = obj.has("commandType") && !obj.get("commandType").isJsonNull()
                    ? obj.get("commandType").getAsString() : null;
            if (typeStr == null) {
                return null;
            }
            UserGameCommand.CommandType type = UserGameCommand.CommandType.valueOf(typeStr);
            if (type == UserGameCommand.CommandType.MAKE_MOVE) {
                return context.deserialize(json, MakeMoveCommand.class);
            }
            String authToken = obj.has("authToken") && !obj.get("authToken").isJsonNull()
                    ? obj.get("authToken").getAsString() : null;
            Integer gameID = obj.has("gameID") && !obj.get("gameID").isJsonNull()
                    ? obj.get("gameID").getAsInt() : null;
            return new UserGameCommand(type, authToken, gameID);
        };
        builder.registerTypeAdapter(UserGameCommand.class, deserializer);
        return builder.create();
    }

}
