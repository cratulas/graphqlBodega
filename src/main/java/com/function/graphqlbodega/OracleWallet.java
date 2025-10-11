package com.function.graphqlbodega;

import java.io.InputStream;
import java.nio.file.*;
import java.sql.Connection;
import java.sql.DriverManager;

public class OracleWallet {
  private static boolean inited = false;

  public static synchronized void init() {
    if (inited) return;
    String tnsAdmin = System.getenv("TNS_ADMIN");
    if (tnsAdmin != null && !tnsAdmin.isBlank()) {
      System.setProperty("oracle.net.tns_admin", tnsAdmin);
      System.out.println("[Wallet] Usando TNS_ADMIN=" + tnsAdmin);
    } else {
      try {
        Path tmp = Files.createTempDirectory("oracle_wallet_");
        copyIfExists("Wallet_BDFullStack3/cwallet.sso", tmp);
        copyIfExists("Wallet_BDFullStack3/ewallet.p12", tmp);
        copyIfExists("Wallet_BDFullStack3/sqlnet.ora", tmp);
        copyIfExists("Wallet_BDFullStack3/tnsnames.ora", tmp);
        System.setProperty("oracle.net.tns_admin", tmp.toString());
        System.out.println("[Wallet] Copiado desde resources a: " + tmp);
      } catch (Exception e) {
        throw new RuntimeException("No hay TNS_ADMIN y no pude preparar wallet desde resources", e);
      }
    }
    System.setProperty("oracle.net.CONNECT_TIMEOUT", "5000");
    System.setProperty("oracle.jdbc.ReadTimeout", "15000");

    inited = true;
  }

  private static void copyIfExists(String res, Path dir) throws Exception {
    try (InputStream in = OracleWallet.class.getClassLoader().getResourceAsStream(res)) {
      if (in != null) {
        Files.copy(in, dir.resolve(res.substring(res.lastIndexOf('/')+1)),
            StandardCopyOption.REPLACE_EXISTING);
      }
    }
  }

  public static Connection getConnection() throws Exception {
    init();
    String url  = required("DB_URL"); 
    String user = required("DB_USER");
    String pass = required("DB_PASS");
    System.out.println("[Wallet] Conectando a " + url + " como " + user);
    return DriverManager.getConnection(url, user, pass);
  }

  private static String required(String k) {
    String v = System.getenv(k);
    if (v == null || v.isBlank()) throw new IllegalStateException("Falta variable de entorno: " + k);
    return v;
  }
}
