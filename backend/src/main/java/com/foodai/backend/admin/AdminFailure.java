package com.foodai.backend.admin;

public final class AdminFailure extends RuntimeException {
    private final int status;
    private final String code;
    public AdminFailure(int status, String code) {
        this(status,code,code);
    }
    public AdminFailure(int status,String code,String message) {
        super(message);
        this.status = status;
        this.code = code;
    }
    public int status() { return status; }
    public String code() { return code; }
}
