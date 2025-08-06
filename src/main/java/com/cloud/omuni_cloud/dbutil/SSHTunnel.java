package com.cloud.omuni_cloud.dbutil;

import com.jcraft.jsch.*;

/**
 * Utility class for creating an SSH tunnel to a MySQL database.
 */
public class SSHTunnel implements AutoCloseable {
    private JSch jsch;
    private Session session;
    private int localPort;
    private boolean isConnected = false;

    // SSH Configuration
    private final String sshHost;
    private final int sshPort;
    private final String sshUsername;
    private final String sshPassword;
    
    // MySQL Configuration
    private final String remoteDbHost;
    private final int remoteDbPort;

    /**
     * Creates a new SSHTunnel instance
     * 
     * @param sshHost SSH hostname
     * @param sshPort SSH port
     * @param sshUsername SSH username
     * @param sshPassword SSH password
     * @param remoteDbHost Remote database host
     * @param remoteDbPort Remote database port
     */
    public SSHTunnel(String sshHost, int sshPort, String sshUsername, String sshPassword,
                    String remoteDbHost, int remoteDbPort) {
        this.sshHost = sshHost;
        this.sshPort = sshPort;
        this.sshUsername = sshUsername;
        this.sshPassword = sshPassword;
        this.remoteDbHost = remoteDbHost;
        this.remoteDbPort = remoteDbPort;
        this.jsch = new JSch();
    }

    /**
     * Establishes an SSH tunnel to the remote database
     * 
     * @return The local port that forwards to the remote database
     * @throws JSchException if there's an error establishing the SSH connection
     */
    public int connect() throws JSchException {
        if (isConnected) {
            return localPort;
        }

        try {
            // Create SSH session
            session = jsch.getSession(sshUsername, sshHost, sshPort);
            session.setPassword(sshPassword);
            
            // Avoid asking for key confirmation
            java.util.Properties config = new java.util.Properties();
            config.put("StrictHostKeyChecking", "no");
            session.setConfig(config);
            
            // Connect to SSH server
            session.connect();
            
            // Get a free local port
            localPort = findFreePort();
            
            // Set up port forwarding
            session.setPortForwardingL(localPort, remoteDbHost, remoteDbPort);
            
            isConnected = true;
            System.out.println("SSH tunnel established on local port: " + localPort);
            
            return localPort;
            
        } catch (JSchException e) {
            close();
            throw new JSchException("Failed to establish SSH tunnel: " + e.getMessage(), e);
        }
    }
    
    /**
     * Closes the SSH tunnel
     */
    @Override
    public void close() {
        if (session != null && session.isConnected()) {
            session.disconnect();
            isConnected = false;
            System.out.println("SSH tunnel closed");
        }
    }
    
    /**
     * Finds a free port on localhost
     * 
     * @return A free port number
     */
    private int findFreePort() {
        try (java.net.ServerSocket socket = new java.net.ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        } catch (Exception e) {
            // If we can't find a free port, use a default one
            return 13306;
        }
    }
    
    /**
     * Checks if the SSH tunnel is connected
     * 
     * @return true if connected, false otherwise
     */
    public boolean isConnected() {
        return isConnected && session != null && session.isConnected();
    }
    
    /**
     * @deprecated Use close() method instead
     */
    @Deprecated
    public void disconnect() {
        close();
    }
    
    @Override
    public void finalize() throws Throwable {
        try {
            close();
        } finally {
            super.finalize();
        }
    }
}
