package websocket.messages;

import chess.ChessGame;

import java.util.Objects;

public class ErrorMessage extends ServerMessage{
    public String message;

    public ErrorMessage(String message){
        super(ServerMessage.ServerMessageType.ERROR);
        this.message = message;
    }

    public String getErrorMessage() {
        return message;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }
        ErrorMessage that = (ErrorMessage) o;
        return Objects.equals(message, that.message);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), message);
    }
}
