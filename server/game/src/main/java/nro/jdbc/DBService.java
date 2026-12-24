package nro.jdbc;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;

/**
 *
 * @author 💖 YTB KhanhDTK 💖
 * 
 *
 */
public class DBService {

    public static String DRIVER = "com.mysql.cj.jdbc.Driver";
    public static String URL = "jdbc:#0://#1:#2/#3";
    public static String DB_HOST = "localhost";
    public static int DB_PORT = 3306;
    public static String DB_NAME = "";
    public static String DB_USER = "root";
    public static String DB_PASSWORD = "123456";
    public static int MAX_CONN = 2;
    private static final Connection[] connections = new Connection[10];

    private static DBService i;
    public static String dbName;

    private ConnPool connPool;

    public static DBService gI() {
        if (i == null) {
            i = new DBService();
        }
        return i;
    }

    private DBService() {
        this.connPool = ConnPool.gI();
    }

    public Connection getConnectionForLogin() throws SQLException {
        return shared(0);
    }

    public Connection getConnectionForLogout() throws SQLException {
        return shared(1);
    }

    public Connection getConnectionForSaveData() throws SQLException {
        return shared(2);
    }

    public Connection getConnectionForGame() throws SQLException {
        return shared(3);
    }

    public Connection getConnectionForClan() throws SQLException {
        return shared(4);
    }

    public Connection getConnectionForAutoSave() throws SQLException {
        return shared(5);
    }

    public Connection getConnectionForSaveHistory() throws SQLException {
        return shared(6);
    }

    public Connection getConnectionForGetPlayer() throws SQLException {
        return shared(7);
    }

    public Connection getConnectionCreatPlayer() throws SQLException {
        return shared(8);
    }

    private static final Connection[] shared = new Connection[10];

    /**
     * Long-lived connection for one purpose (login, save, game...). Many callers wrap it in
     * try-with-resources, which used to close it under every other thread still using it;
     * the returned proxy ignores close(). The real connection is reopened when it goes bad.
     */
    private synchronized Connection shared(int slot) throws SQLException {
        Connection real = connections[slot];
        if (real != null && !real.isClosed() && real.isValid(10)) {
            return shared[slot];
        }
        if (real != null) {
            try {
                real.close();
            } catch (SQLException ignored) {
            }
        }
        try {
            real = getConnection();
        } catch (Exception e) {
            throw new SQLException("cannot open DB connection", e);
        }
        connections[slot] = real;
        final Connection target = real;
        shared[slot] = (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if (method.getName().equals("close") && method.getParameterCount() == 0) {
                        return null;
                    }
                    try {
                        return method.invoke(target, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
        return shared[slot];
    }

    public Connection getConnection() throws Exception {
        // return this.connPool.getConnection();
        return DBHika.getConnection();
    }

    public void release(Connection con) {
        // this.connPool.free(con);
    }

    public int currentActive() {
        return -1;
    }

    public int currentIdle() {
        return -1;
    }

}
