package ru.arklual.ds6.network;

public final class MessageTypes {

    private MessageTypes() { }

    public static final String CLIENT_TRANSFER       = "CLIENT_TRANSFER";
    public static final String CLIENT_BALANCE        = "CLIENT_BALANCE";
    public static final String CLIENT_LIST_TX        = "CLIENT_LIST_TX";
    public static final String CLIENT_TX_LOG         = "CLIENT_TX_LOG";
    public static final String CLIENT_CLUSTER_DUMP   = "CLIENT_CLUSTER_DUMP";
    public static final String CLIENT_SET_BALANCE    = "CLIENT_SET_BALANCE";
    public static final String CLIENT_SET_DELAY      = "CLIENT_SET_DELAY";
    public static final String CLIENT_ARM_CRASH      = "CLIENT_ARM_CRASH";
    public static final String CLIENT_SET_RPC_TIMEOUT = "CLIENT_SET_RPC_TIMEOUT";
    public static final String CLIENT_SET_RPC_RETRIES = "CLIENT_SET_RPC_RETRIES";
    public static final String CLIENT_COMPACT_WAL    = "CLIENT_COMPACT_WAL";

    public static final String RESPONSE              = "RESPONSE";

    public static final String PREPARE               = "PREPARE";
    public static final String COMMIT                = "COMMIT";
    public static final String ABORT                 = "ABORT";

    public static final String ADMIN_SET_BALANCE     = "ADMIN_SET_BALANCE";
    public static final String ADMIN_DUMP            = "ADMIN_DUMP";
    public static final String ADMIN_TX_LOG          = "ADMIN_TX_LOG";
    public static final String ADMIN_SET_DELAY       = "ADMIN_SET_DELAY";
    public static final String ADMIN_ARM_CRASH       = "ADMIN_ARM_CRASH";
    public static final String ADMIN_COMPACT_WAL     = "ADMIN_COMPACT_WAL";

    public static final String VOTE                  = "VOTE";
    public static final String ACK                   = "ACK";
    public static final String STATUS_QUERY          = "STATUS_QUERY";
    public static final String STATUS_RESPONSE       = "STATUS_RESPONSE";
}
