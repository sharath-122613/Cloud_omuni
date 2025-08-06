package com.cloud.omuni_cloud.dbutil.config;

import java.util.HashMap;
import java.util.Map;

/**
 * Configuration class to manage multiple database connection settings
 */
public class DatabaseConfig {
    private static final Map<String, DbConnectionConfig> configs = new HashMap<>();
    
    // Initialize with some default configurations
    static {
        // Example configuration - replace with your actual database configurations
        addDatabaseConfig("db1", new DbConnectionConfig(
            "10.10.10.10",  // host
            "3306",         // port
            "database1",    // database name
            "username1",    // username
            "password1"     // password
        ));
        
        addDatabaseConfig("db2", new DbConnectionConfig(
            "10.10.10.10",
            "3306",
            "database2",
            "username2",
            "password2"
        ));
    }
    
    /**
     * Add or update a database configuration
     * @param name Unique name for this database configuration
     * @param config Database connection configuration
     */
    public static void addDatabaseConfig(String name, DbConnectionConfig config) {
        configs.put(name, config);
    }
    
    /**
     * Get a database configuration by name
     * @param name Name of the database configuration
     * @return Database connection configuration
     * @throws IllegalArgumentException if the configuration doesn't exist
     */
    public static DbConnectionConfig getDatabaseConfig(String name) {
        if (!configs.containsKey(name)) {
            throw new IllegalArgumentException("No database configuration found for: " + name);
        }
        return configs.get(name);
    }
    
    /**
     * Get all database configurations
     * @return Map of all database configurations
     */
    public static Map<String, DbConnectionConfig> getAllConfigs() {
        return new HashMap<>(configs);
    }
    
    /**
     * Clears all database configurations.
     * This is primarily intended for testing purposes.
     */
    public static void clearDatabaseConfigs() {
        configs.clear();
    }
}
