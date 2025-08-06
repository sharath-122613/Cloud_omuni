package com.cloud.omuni_cloud.dbutil;

import com.cloud.omuni_cloud.dbutil.config.DbConnectionConfig;
import java.sql.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Utility class to simplify common database operations using DatabaseConnection.
 * Provides a higher-level interface for executing queries and updates.
 */
public class DatabaseManager implements AutoCloseable {
    private final DatabaseConnection dbConnection;
    private final String configName;

    /**
     * Creates a new DatabaseManager for the specified configuration
     * @param configName Name of the database configuration to use
     */
    public DatabaseManager(String configName) {
        this.dbConnection = DatabaseConnection.getInstance();
        this.configName = configName;
    }

    /**
     * Executes a SELECT query and returns the results as a list of maps
     * @param query The SQL query to execute
     * @param params Optional query parameters
     * @return List of maps representing the result set rows
     * @throws SQLException if a database access error occurs
     */
    public List<Map<String, Object>> executeQuery(String query, Object... params) throws SQLException {
        List<Map<String, Object>> results = new ArrayList<>();
        
        try (Connection conn = dbConnection.getConnection(configName);
             PreparedStatement stmt = conn.prepareStatement(query)) {
            
            // Set parameters if any
            if (params != null) {
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }
            }
            
            // Execute query and process results
            try (ResultSet rs = stmt.executeQuery()) {
                ResultSetMetaData metaData = rs.getMetaData();
                int columnCount = metaData.getColumnCount();
                
                while (rs.next()) {
                    Map<String, Object> row = new HashMap<>();
                    for (int i = 1; i <= columnCount; i++) {
                        String columnName = metaData.getColumnLabel(i);
                        Object value = rs.getObject(i);
                        row.put(columnName, value);
                    }
                    results.add(row);
                }
            }
        } catch (ClassNotFoundException e) {
            throw new SQLException("Database driver not found", e);
        }
        
        return results;
    }

    /**
     * Executes an INSERT, UPDATE, or DELETE statement
     * @param query The SQL statement to execute
     * @param params Optional statement parameters
     * @return The number of rows affected
     * @throws SQLException if a database access error occurs
     */
    public int executeUpdate(String query, Object... params) throws SQLException {
        try (Connection conn = dbConnection.getConnection(configName);
             PreparedStatement stmt = conn.prepareStatement(query)) {
            
            // Set parameters if any
            if (params != null) {
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }
            }
            
            return stmt.executeUpdate();
        } catch (ClassNotFoundException e) {
            throw new SQLException("Database driver not found", e);
        }
    }

    /**
     * Checks if a record exists in the specified table matching the given conditions
     * @param tableName Name of the table to check
     * @param conditions Column-value pairs for the WHERE clause
     * @return true if a matching record exists, false otherwise
     * @throws SQLException if a database access error occurs
     */
    public boolean recordExists(String tableName, Map<String, Object> conditions) throws SQLException {
        if (tableName == null || tableName.trim().isEmpty()) {
            throw new IllegalArgumentException("Table name cannot be null or empty");
        }
        
        if (conditions == null || conditions.isEmpty()) {
            throw new IllegalArgumentException("At least one condition must be provided");
        }
        
        StringBuilder query = new StringBuilder("SELECT 1 FROM " + tableName + " WHERE ");
        List<Object> params = new ArrayList<>();
        
        int i = 0;
        for (Map.Entry<String, Object> entry : conditions.entrySet()) {
            if (i++ > 0) {
                query.append(" AND ");
            }
            query.append(entry.getKey()).append(" = ?");
            params.add(entry.getValue());
        }
        query.append(" LIMIT 1");
        
        List<Map<String, Object>> results = executeQuery(query.toString(), params.toArray());
        return !results.isEmpty();
    }

    /**
     * Gets a single value from the database
     * @param query The SQL query to execute
     * @param params Optional query parameters
     * @return The value of the first column of the first row, or null if no results
     * @throws SQLException if a database access error occurs
     */
    public Object getSingleValue(String query, Object... params) throws SQLException {
        List<Map<String, Object>> results = executeQuery(query, params);
        if (results.isEmpty() || results.get(0).isEmpty()) {
            return null;
        }
        return results.get(0).values().iterator().next();
    }

    /**
     * Closes the database connection for this manager
     * @throws SQLException if an error occurs while closing the connection
     */
    @Override
    public void close() throws SQLException {
        try {
            dbConnection.close(configName);
        } catch (Exception e) {
            throw new SQLException("Error closing database manager", e);
        }
    }
    
    /**
     * Gets the underlying database connection
     * @return the database connection
     * @throws SQLException if a database access error occurs
     * @throws ClassNotFoundException if the database driver is not found
     */
    public Connection getConnection() throws SQLException, ClassNotFoundException {
        return dbConnection.getConnection(configName);
    }
}
