package database;

public final class DatabaseException extends java.io.IOException {
    private static final long serialVersionUID = 1L;
    public DatabaseException(Throwable cause) { super("Local database operation failed", cause); }
    public DatabaseException(String reason) { this(new java.sql.SQLException(reason)); }
}
