package client;

import chess.ChessGame;
import model.AuthData;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.util.Arrays;
import java.util.Collection;

public class ChessClient implements ServerMessageObserver{

    private String currentUser;
    private ChessGame currentGame;
    private boolean isWhitePerspective;
    private String authToken;
    ServerFacade serverFacade;
    private boolean loggedIn;
    private boolean inGame;

    public ChessClient(int serverPort){
        this.serverFacade = new ServerFacade(serverPort);
        this.loggedIn = false;
        this.inGame = false;
    }

    public String eval(String input) throws Exception {
        var token = input.toLowerCase().split(" ");
        var cmd = (token.length > 0) ? token[0] : "help";
        var params = Arrays.copyOfRange(token, 1, token.length);

        if(!loggedIn) {
            return switch (cmd) {
                case "register" -> helpRegister(params);
                case "login" -> helpLogin(params);
                case "quit" -> "quit";
                case "help" -> help();
                default -> "Unknown command. Type 'help'.\n";
            };
        } else {
            if(!inGame) {
                return switch (cmd) {
                    case "creategame" -> helpCreateGame(params);
                    case "joingame" -> helpJoinGame(params);
                    case "listgames" -> helpListGames(params);
                    case "logout" -> helpLogout(params);
                    case "quit" -> "quit";
                    case "help" -> help();
                    default -> "Unknown command. Type 'help'.\n";
                };
            }
            else {
                return switch (cmd) {
                    case "redraw" -> helpRedraw();
                    case "leave" -> helpLeave(params);
                    case "quit" -> "quit";
                    case "help" -> help();
                    default -> "Unknown command. Type 'help'.\n";
                };
            }
        }
    }

    private String helpLeave(String[] params) {
        if(params.length != 0){
            return "Expected: leave\n";
        }
        inGame = false;
        return "Left game\n";
    }

    private String helpRedraw() {
        if(currentGame == null){
            return "No active game.\n";
        }
        return BoardDrawer.drawBoard(currentGame.getBoard(), isWhitePerspective);
    }

    private String helpLogout(String[] params) throws Exception {
        if(params.length != 0){
            return "Expected: logout\n";
        }
        serverFacade.logout(authToken);
        String loggedOutUser = currentUser;
        this.currentUser = null;
        this.authToken = null;
        try {
            loggedIn = false;
            return String.format("Successfully logged out user %s.\n", loggedOutUser);
        } catch (Exception e){
            return "Logout failed: " + e.getMessage() + "\n";
        }
    }

    private String helpListGames(String[] params) {
        if(params.length != 0){
            return "Expected: listgames\n";
        }
        try {
            Collection<GameInfo> games = serverFacade.listGame(authToken);
            if (games.isEmpty()){
                return "No games are available.\n";
            }
            StringBuilder built = createBuilt(games);
            return built.toString();
        } catch (Exception e){
            return "Listing games failed: " + e.getMessage() + "\n";
        }
    }

    private static StringBuilder createBuilt(Collection<GameInfo> games) {
        StringBuilder built = new StringBuilder();
        built.append("---- Current Games ----\n");
        int id = 1;
        for(var game: games){
            built.append(String.format("%d %s (White: %s, Black: %s)\n",
                    id++,
                    game.gameName(),
                    game.whiteUsername() != null ? game.whiteUsername() : "<empty>",
                    game.blackUsername() != null ? game.blackUsername() : "<empty>"));
        }
        return built;
    }

    private String helpJoinGame(String[] params) {
        if (params.length != 2) {
            return "Expected: joingame <playerColor> <gameID>\n";
        }

        String playerColor = params[0].toUpperCase();
        if (!playerColor.equals("WHITE") && !playerColor.equals("BLACK") && !playerColor.equals("OBSERVER")) {
            return "Invalid color. Choose WHITE, BLACK, or OBSERVER.\n";
        }

        int gameID;
        try {
            gameID = Integer.parseInt(params[1]);
        } catch (NumberFormatException e) {
            return "Input formatted incorrectly.\n";
        }

        try {
            if (!playerColor.equals("OBSERVER")) {
                serverFacade.joinGame(playerColor, gameID, authToken);
            }

            this.isWhitePerspective = playerColor.equals("WHITE");
            this.inGame = true;

            serverFacade.connectWebSocket(this);
            UserGameCommand connectCommand = new UserGameCommand(
                    UserGameCommand.CommandType.CONNECT, authToken, gameID);
            serverFacade.sendCommand(connectCommand);

            return String.format("Joined game %d as %s.\n", gameID, playerColor);
        } catch (Exception e) {
            this.inGame = false;
            return "Game joining failed: " + e.getMessage() + "\n";
        }
    }

    private String helpCreateGame(String[] params) throws Exception {
        if(params.length != 1){
            return "Expected: creategame <gameName>\n";
        }

        String gameName = params[0];

        try {
            serverFacade.createGame(gameName,authToken);
            return String.format("Successfully created game: %s.\n", gameName);
        } catch (Exception e){
            return "Game creation failed: " + e.getMessage() + "\n";
        }
    }

    public String helpRegister(String[] params) throws Exception {
        if(params.length != 3){
            return "Expected: register <username> <password> <email>\n";
        }

        String username = params[0];
        String password = params[1];
        String email = params[2];

        try {
            AuthData auth = serverFacade.register(username,password,email);
            this.authToken = auth.authToken();
            this.currentUser = auth.username();
            loggedIn = true;
            return String.format("Successfully registered user %s.\n", currentUser);
        } catch (Exception e){
            return "Registration failed: " + e.getMessage() + "\n";
        }
    }

    public String helpLogin(String[] params) throws Exception{
        if(params.length != 2){
            return "Expected: login <username> <password>\n";
        }

        String username = params[0];
        String password = params[1];

        try {
            AuthData auth = serverFacade.login(username,password);
            this.authToken = auth.authToken();
            this.currentUser = auth.username();
            loggedIn = true;
            return String.format("Successfully logged in user %s.\n", currentUser);
        } catch (Exception e) {
            return "Login failed: " + e.getMessage() + "\n";
        }
    }

    public String help() throws Exception {
        if (!loggedIn) {
            return "Use one of the following commands: register <username> <password> <email>  login <username> <password> quit";
        }
        else {
            if (!inGame) {
                return "Use one of the following commands: listgames  creategame  joingame  logout  quit";
            }
            else {
                return "Use one of the following commands: redraw leave quit";
            }
        }
    }

    @Override
    public void notify(ServerMessage message) {
        if (message == null || message.getServerMessageType() == null) {
            return;
        }

        switch (message.getServerMessageType()) {
            case LOAD_GAME -> {
                if(message instanceof LoadGameMessage loadGameMessage) {
                    this.currentGame = loadGameMessage.getGame();
                    System.out.println();
                    System.out.println(helpRedraw());
                    printPrompt();
                }
            }
            case NOTIFICATION -> {
                if(message instanceof NotificationMessage notificationMessage) {
                    System.out.println();
                    System.out.println(notificationMessage.getMessage());
                    printPrompt();
                }
            }
            case ERROR -> {
                if (message instanceof ErrorMessage errorMessage) {
                    System.out.println();
                    System.out.println(errorMessage.getErrorMessage());
                    printPrompt();
                }
            }
        }
    }

    private void printPrompt() {
        System.out.print(">>> ");
        System.out.flush();
    }
}
