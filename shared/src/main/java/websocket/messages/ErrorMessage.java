package websocket.messages;

import chess.ChessGame;

import java.util.Objects;

public class ErrorMessage extends ServerMessage{
    public String errormessage;

    public ErrorMessage(String errormessage){
        super(ServerMessage.ServerMessageType.ERROR);
        this.errormessage = errormessage;
    }

    public String getErrorMessage() {
        return errormessage;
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
        return Objects.equals(errormessage, that.errormessage);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), errormessage);
    }
}
