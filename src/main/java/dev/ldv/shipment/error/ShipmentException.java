package dev.ldv.shipment.error;

public class ShipmentException extends RuntimeException {
    private final ErrorCode errorCode;

    public ShipmentException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
