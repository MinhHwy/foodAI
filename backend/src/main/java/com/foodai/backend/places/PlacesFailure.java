package com.foodai.backend.places;

public final class PlacesFailure extends RuntimeException {
    final int status;
    final String code;
    public PlacesFailure(int status, String code, String safeMessage) {
        super(safeMessage); this.status = status; this.code = code;
    }
    public int status() { return status; }
    public String code() { return code; }
}
