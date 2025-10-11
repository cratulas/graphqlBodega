package com.function.graphqlbodega;

import java.sql.*;
import java.util.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.OffsetDateTime;
import java.util.UUID;

public class DaoBodega {

  public Map<String,Object> create(String nombre, String dir, String activo) throws Exception {
    try (var con = OracleWallet.getConnection();
         var ps = con.prepareStatement(
           "INSERT INTO BODEGA(NOMBRE,DIRECCION,ACTIVO) VALUES(?,?,?)",
           new String[]{"ID"})) {
      ps.setString(1, nombre);
      ps.setString(2, dir);
      ps.setString(3, activo==null?"S":activo);
      ps.executeUpdate();
      try (var rs = ps.getGeneratedKeys()) { rs.next(); return findById(rs.getLong(1)); }
    }
  }

  public Map<String,Object> findById(long id) throws Exception {
    try (var con = OracleWallet.getConnection();
         var ps = con.prepareStatement("SELECT ID,NOMBRE,DIRECCION,ACTIVO FROM BODEGA WHERE ID=?")) {
      ps.setLong(1,id);
      try (var rs = ps.executeQuery()) { return rs.next()? map(rs):null; }
    }
  }

  public List<Map<String,Object>> list(int page,int size) throws Exception {
    String sql = """
      SELECT * FROM (SELECT t.*, ROW_NUMBER() OVER(ORDER BY ID) rn FROM BODEGA t WHERE ACTIVO='S')
      WHERE rn BETWEEN ? AND ?""";
    int from = page*size+1, to = from+size-1;
    try (var con = OracleWallet.getConnection(); var ps = con.prepareStatement(sql)) {
      ps.setInt(1, from); ps.setInt(2, to);
      try (var rs = ps.executeQuery()) {
        var out = new ArrayList<Map<String,Object>>();
        while (rs.next()) out.add(map(rs)); return out;
      }
    }
  }

  public Map<String,Object> update(long id, String n, String d, String a) throws Exception {
    try (var con = OracleWallet.getConnection();
         var ps = con.prepareStatement(
           "UPDATE BODEGA SET NOMBRE=COALESCE(?,NOMBRE),DIRECCION=COALESCE(?,DIRECCION),ACTIVO=COALESCE(?,ACTIVO) WHERE ID=?")) {
      ps.setString(1, n); ps.setString(2, d); ps.setString(3, a); ps.setLong(4, id);
      ps.executeUpdate(); 
      return findById(id);
    }
  }


  public boolean softDelete(long id) throws Exception {
    try (var con = OracleWallet.getConnection();
         var ps = con.prepareStatement("UPDATE BODEGA SET ACTIVO='N' WHERE ID=? AND ACTIVO='S'")) {
      ps.setLong(1,id); 
      boolean deleted = ps.executeUpdate()>0;
      if (deleted) {
        publicarEventoBodegaEliminada(id);
      }
      return deleted;
    }
  }


  private Map<String,Object> map(ResultSet rs) throws Exception {
    return Map.of(
      "id", rs.getLong("ID"),
      "nombre", rs.getString("NOMBRE"),
      "direccion", rs.getString("DIRECCION"),
      "activo", rs.getString("ACTIVO")
    );
  }

  private void publicarEventoBodegaEliminada(long bodegaId) {
    try {
      String endpoint = System.getenv("EVENT_GRID_TOPIC_ENDPOINT");
      String key      = System.getenv("EVENT_GRID_ACCESS_KEY");
      if (endpoint == null || endpoint.isBlank() || key == null || key.isBlank()) {
        throw new IllegalStateException("Faltan EVENT_GRID_TOPIC_ENDPOINT / EVENT_GRID_TOPIC_KEY");
      }

      String payload = """
      [{
        "id": "%s",
        "eventType": "BodegaEliminada",
        "subject": "bodega/eliminada",
        "eventTime": "%s",
        "data": { "bodegaId": %d },
        "dataVersion": "1.0"
      }]
      """.formatted(UUID.randomUUID(), OffsetDateTime.now().toString(), bodegaId);

      HttpRequest req = HttpRequest.newBuilder()
        .uri(URI.create(endpoint))
        .header("Content-Type", "application/json")
        .header("aeg-sas-key", key)
        .POST(HttpRequest.BodyPublishers.ofString(payload))
        .build();

      HttpResponse<String> res = HttpClient.newHttpClient()
        .send(req, HttpResponse.BodyHandlers.ofString());

      System.out.println("[EventGrid] BodegaEliminada publicado → HTTP " + res.statusCode());
    } catch (Exception e) {
      System.err.println("[EventGrid] Error publicando BodegaEliminada: " + e.getMessage());
    }
  }
}
