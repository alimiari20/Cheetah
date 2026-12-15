package database;

import java.sql.*;

@FunctionalInterface
public interface DatabaseTransaction<T> {
    T execute(Connection connection) throws SQLException;
}
