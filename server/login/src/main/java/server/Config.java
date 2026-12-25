// Decompiled with: VMN
package server;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;
import java.util.function.BiConsumer;

public class Config {

    private short listen;
    private String bindHost;
    private String driver;
    private String username;
    private String password;
    private String dbName;
    private String host;
    private short port;
    private short testmode;
    private int secondWaitLogin;

    public Config(String path) {
        try {
            System.out.println("load config");
            FileInputStream input = new FileInputStream(new File(path));
            Properties props = new Properties();
            props.load(new InputStreamReader((InputStream) input, StandardCharsets.UTF_8));
            // never print secrets to the console/log
            props.forEach((BiConsumer<? super Object, ? super Object>) ((BiConsumer<Object, Object>) (t,
                    u) -> System.out.println(String.format("Config - %s: %s", t,
                            String.valueOf(t).toLowerCase().contains("password") ? "***" : u))));
            // -Dserver.port=... wins over server.ini, e.g. for tests when 3105 is taken
            this.listen = Short.parseShort(System.getProperty("server.port", props.getProperty("server.port")).trim());
            // only the game server on this machine needs the login server: loopback by default
            this.bindHost = System.getProperty("server.host", props.getProperty("server.host", "127.0.0.1")).trim();
            this.driver = props.getProperty("db.driver");
            this.username = props.getProperty("db.user");
            this.password = props.getProperty("db.password");
            this.dbName = props.getProperty("db.name");
            this.host = props.getProperty("db.host");
            this.port = Short.parseShort(props.getProperty("db.port"));
            this.testmode = Short.parseShort(props.getProperty("admin.mode"));
            this.secondWaitLogin = props.containsKey("wait.login")
                    ? (int) Short.parseShort(props.getProperty("wait.login"))
                    : 5;
        } catch (IOException ex) {
            ex.printStackTrace();
        }
    }

    public String getJdbcUrl() {
        return "jdbc:mysql://" + this.host + ":" + this.port + "/" + this.dbName;
    }

    public short getListen() {
        return this.listen;
    }

    public String getBindHost() {
        return this.bindHost;
    }

    public String getDriver() {
        return this.driver;
    }

    public String getUsername() {
        return this.username;
    }

    public String getPassword() {
        return this.password;
    }

    public String getDbName() {
        return this.dbName;
    }

    public String getHost() {
        return this.host;
    }

    public short getPort() {
        return this.port;
    }

    public short getTestmode() {
        return this.testmode;
    }

    public int getSecondWaitLogin() {
        return this.secondWaitLogin;
    }

    public void setListen(short listen) {
        this.listen = listen;
    }

    public void setDriver(String driver) {
        this.driver = driver;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public void setPassword(String password) {
        this.password = password;
    }

    public void setDbName(String dbName) {
        this.dbName = dbName;
    }

    public void setHost(String host) {
        this.host = host;
    }

    public void setPort(short port) {
        this.port = port;
    }

    public void setTestmode(short testmode) {
        this.testmode = testmode;
    }

    public void setSecondWaitLogin(int secondWaitLogin) {
        this.secondWaitLogin = secondWaitLogin;
    }
}
