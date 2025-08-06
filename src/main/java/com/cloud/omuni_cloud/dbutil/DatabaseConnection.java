package com.cloud.omuni_cloud.dbutil;

import com.cloud.omuni_cloud.dbutil.config.DbConnectionConfig;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import java.sql.*;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Utility class for managing multiple MySQL database connections with connection pooling and SSH tunneling.
 */
public class DatabaseConnection {
    private static final String JDBC_URL = "jdbc:mysql://%s:%s/%s";
    
    // Connection pool map (connection name -> Connection)
    private final Map<String, Connection> connectionPool = new ConcurrentHashMap<>();
    
    // SSH sessions map (connection name -> Session)
    private final Map<String, Session> sshSessions = new ConcurrentHashMap<>();
    
    // Singleton instance
    private static volatile DatabaseConnection instance;
    
    // Private constructor to prevent instantiation
    private DatabaseConnection() {
        // Initialize the connection pool
        Runtime.getRuntime().addShutdownHook(new Thread(this::closeAllConnections));
    }
    
    /**
     * Gets the singleton instance of DatabaseConnection
     * @return DatabaseConnection instance
     */
    public static DatabaseConnection getInstance() {
        if (instance == null) {
            synchronized (DatabaseConnection.class) {
                if (instance == null) {
                    instance = new DatabaseConnection();
                }
            }
        }
        return instance;
    }
    
    /**
     * Gets a database connection for the specified configuration name
     * @param configName Name of the database configuration to use
     * @return A database connection
     * @throws SQLException if connection fails
     * @throws ClassNotFoundException if MySQL driver is not found
     */
    public Connection getConnection(String configName) throws SQLException, ClassNotFoundException {
        // Check if we already have a connection in the pool
        if (connectionPool.containsKey(configName)) {
            Connection conn = connectionPool.get(configName);
            if (conn != null && !conn.isClosed()) {
                // Test if the connection is still valid
                try (java.sql.Statement stmt = conn.createStatement()) {
                    stmt.execute("SELECT 1");
                    return conn;
                } catch (SQLException e) {
                    // Connection is no longer valid, remove it from the pool
                    connectionPool.remove(configName);
                    // Continue to create a new connection
                }
            }
        }
        
        // Get the database configuration
        DbConnectionConfig config = com.cloud.omuni_cloud.dbutil.config.DatabaseConfig.getDatabaseConfig(configName);
        
        // If SSH is required, set up the tunnel first
        if (config.useSsh()) {
            try {
                int localPort = setupSshTunnel(configName, config);
                // Update the port to use the local tunnel port
                config = new DbConnectionConfig("localhost", String.valueOf(localPort), 
                    config.getDatabase(), config.getUsername(), config.getPassword());
            } catch (JSchException e) {
                throw new SQLException("Failed to establish SSH tunnel: " + e.getMessage(), e);
            }
        }
        
        // Create a new connection
        Connection conn = createConnection(config);
        connectionPool.put(configName, conn);
        return conn;
    }
    
    /**
     * Sets up an SSH tunnel for the database connection
     * @param configName Name of the configuration
     * @param config Database configuration
     * @return The local port the tunnel is using
     * @throws JSchException if SSH tunnel setup fails
     */
    private int setupSshTunnel(String configName, DbConnectionConfig config) throws JSchException {
        JSch jsch = new JSch();
        Session session = jsch.getSession(config.getSshUsername(), config.getSshHost(), config.getSshPort());
        session.setPassword(config.getSshPassword());
        
        // Avoid asking for key confirmation
        java.util.Properties sshConfig = new java.util.Properties();
        sshConfig.put("StrictHostKeyChecking", "no");
        session.setConfig(sshConfig);
        
        // Connect to the SSH server
        session.connect();
        
        // Set up port forwarding
        int localPort = config.getSshLocalPort();
        session.setPortForwardingL(localPort, config.getHost(), Integer.parseInt(config.getPort()));
        
        // Store the session for later cleanup
        sshSessions.put(configName, session);
        
        System.out.println("SSH tunnel established on local port: " + localPort);
        return localPort;
    }
    
    /**
     * Creates a new database connection using the provided configuration
     * @param config Database configuration
     * @return A new database connection
     * @throws SQLException if connection fails
     * @throws ClassNotFoundException if MySQL driver is not found
     */
    private Connection createConnection(DbConnectionConfig config) throws SQLException, ClassNotFoundException {
        // Load MySQL JDBC Driver
        Class.forName("com.mysql.cj.jdbc.Driver");
        
        // Set connection properties with additional parameters for better compatibility
        Properties properties = new Properties();
        properties.setProperty("user", config.getUsername());
        properties.setProperty("password", config.getPassword());
        properties.setProperty("useSSL", "false");
        properties.setProperty("autoReconnect", "true");
        properties.setProperty("allowPublicKeyRetrieval", "true");
        properties.setProperty("useUnicode", "true");
        properties.setProperty("characterEncoding", "UTF-8");
        properties.setProperty("serverTimezone", "UTC");
        properties.setProperty("verifyServerCertificate", "false");
        properties.setProperty("allowMultiQueries", "true");
        
        // Create connection URL with additional parameters
        String connectionUrl = String.format(JDBC_URL, config.getHost(), config.getPort(), config.getDatabase()) + 
            "?useSSL=false" +
            "&allowPublicKeyRetrieval=true" +
            "&autoReconnect=true" +
            "&useUnicode=true" +
            "&characterEncoding=UTF-8" +
            "&serverTimezone=UTC" +
            "&verifyServerCertificate=false" +
            "&allowMultiQueries=true";
            
        System.out.println("Connecting to database: " + config.getDatabase() + " at " + 
            config.getHost() + ":" + config.getPort());
        
        // Set connection timeout
        DriverManager.setLoginTimeout(10);
        
        // Create and return the connection
        return DriverManager.getConnection(connectionUrl, properties);
    }
    
    /**
     * @param host Database host
     * @param port Database port
     * @param database Database name (can be empty for server connection)
     * @param username Database username
     * @param password Database password
     * @return A new database connection
     * @throws SQLException if connection fails
     * @throws ClassNotFoundException if MySQL driver is not found
     * @deprecated Use getConnection(String) with DatabaseConfig instead
     */
    @Deprecated
    public Connection connect(String host, String port, String database, String username, String password) 
            throws SQLException, ClassNotFoundException {
        
        // Create a temporary configuration
        DbConnectionConfig config = new DbConnectionConfig(host, port, database, username, password);
        
        // Get a connection using the configuration
        return createConnection(config);
    }
    
    /**
     * Closes a specific database connection and its associated SSH tunnel if any
     * @param configName Name of the database configuration to close
     * @throws SQLException if closing the connection fails
     */
    public void close(String configName) throws SQLException {
        // Close the database connection if it exists
        if (connectionPool.containsKey(configName)) {
            Connection conn = connectionPool.get(configName);
            if (conn != null && !conn.isClosed()) {
                try {
                    conn.close();
                } catch (SQLException e) {
                    System.err.println("Error closing database connection " + configName + ": " + e.getMessage());
                    throw e;
                }
            }
            connectionPool.remove(configName);
        }
        
        // Close the SSH session if it exists
        if (sshSessions.containsKey(configName)) {
            Session session = sshSessions.get(configName);
            if (session != null && session.isConnected()) {
                session.disconnect();
            }
            sshSessions.remove(configName);
        }
    }
    
    /**
     * Closes all database connections and SSH sessions
     */
    public void closeAllConnections() {
        // Close all database connections
        for (Map.Entry<String, Connection> entry : connectionPool.entrySet()) {
            try {
                if (entry.getValue() != null && !entry.getValue().isClosed()) {
                    entry.getValue().close();
                }
            } catch (SQLException e) {
                System.err.println("Error closing database connection " + entry.getKey() + ": " + e.getMessage());
            }
        }
        connectionPool.clear();
        
        // Close all SSH sessions
        for (Map.Entry<String, Session> entry : sshSessions.entrySet()) {
            if (entry.getValue() != null && entry.getValue().isConnected()) {
                entry.getValue().disconnect();
            }
        }
        sshSessions.clear();
        
        System.out.println("All database connections and SSH sessions have been closed.");
    }
    
    /**
     * Validates if a value exists in the specified table and column
     * @param configName Name of the database configuration to use
     * @param tableName Name of the table to query
     * @param columnName Name of the column to check
     * @param value Value to validate
     * @return true if value exists, false otherwise
     * @throws SQLException if query execution fails
     * @throws IllegalStateException if not connected to database
     */
    public boolean validateValueExists(String configName, String tableName, String columnName, String value) 
            throws SQLException, IllegalStateException, ClassNotFoundException {
        
        try (Connection conn = getConnection(configName);
             PreparedStatement stmt = conn.prepareStatement(
                 String.format("SELECT 1 FROM %s WHERE %s = ? LIMIT 1", 
                     sanitizeIdentifier(tableName), 
                     sanitizeIdentifier(columnName)))) {
            
            stmt.setString(1, value);
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }
    
    /**
     * Validates if a row exists based on multiple conditions
     * @param configName Name of the database configuration to use
     * @param tableName Name of the table to query
     * @param conditions Array of condition strings (e.g., ["column1 = ?", "column2 > ?"])
     * @param params Array of parameter values corresponding to the conditions
     * @return true if row exists, false otherwise
     * @throws SQLException if query execution fails
     * @throws IllegalStateException if not connected to database
     */
    public boolean validateRowExists(String configName, String tableName, String[] conditions, Object[] params) 
            throws SQLException, IllegalStateException, ClassNotFoundException {
        
        if (conditions == null || conditions.length == 0) {
            throw new IllegalArgumentException("At least one condition must be provided");
        }
        
        StringBuilder query = new StringBuilder("SELECT 1 FROM ")
                .append(sanitizeIdentifier(tableName))
                .append(" WHERE ");
        
        // Add all conditions
        query.append(String.join(" AND ", conditions));
        query.append(" LIMIT 1");
        
        try (Connection conn = getConnection(configName);
             PreparedStatement stmt = conn.prepareStatement(query.toString())) {
            
            // Set all parameters
            if (params != null) {
                for (int i = 0; i < params.length; i++) {
                    stmt.setObject(i + 1, params[i]);
                }
            }
            
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next();
            }
        }
    }
    
    /**
     * Sanitizes SQL identifiers to prevent SQL injection
     * @param identifier the identifier to sanitize
     * @return the sanitized identifier
     */
    private String sanitizeIdentifier(String identifier) {
        if (identifier == null || identifier.trim().isEmpty()) {
            throw new IllegalArgumentException("Identifier cannot be null or empty");
        }
        
        // Simple validation - only allow alphanumeric characters and underscores
        if (!identifier.matches("^[a-zA-Z0-9_]+$")) {
            throw new IllegalArgumentException("Invalid identifier: " + identifier + ". Only alphanumeric characters and underscores are allowed.");
        }
        
        return identifier;
    }
    
    /**
     * Gets the connection pool for testing purposes
     * @return the connection pool map
     */
    Map<String, Connection> getConnectionPoolForTesting() {
        return connectionPool;
    }
}
