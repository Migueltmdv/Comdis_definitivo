package chat;

import java.sql.*;
import java.util.*;
import java.security.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import static chat.Api.*;

final class Almacen {
    private final Connection db;
    private final SecureRandom azar = new SecureRandom();

    Almacen(String ruta, boolean estatico) throws SQLException {
        db = DriverManager.getConnection("jdbc:h2:file:" + ruta);
        actualizar("CREATE TABLE IF NOT EXISTS cuenta(nombre VARCHAR PRIMARY KEY, sal VARBINARY NOT NULL, hash VARBINARY NOT NULL)");
        actualizar("CREATE TABLE IF NOT EXISTS amistad(a VARCHAR REFERENCES cuenta, b VARCHAR REFERENCES cuenta, PRIMARY KEY(a,b), CHECK(a<b))");
        actualizar("CREATE TABLE IF NOT EXISTS solicitud(origen VARCHAR REFERENCES cuenta, destino VARCHAR REFERENCES cuenta, PRIMARY KEY(origen,destino), CHECK(origen<>destino))");
        if (estatico && !existe("ana")) {
            transaccion(() -> {
                for (String n : List.of("ana","bruno","carla")) crear(n, "practica123");
                vincular("ana","bruno");
                vincular("bruno","carla");
            });
        }
    }

    private PreparedStatement preparar(String sql, Object... args) throws SQLException {
        PreparedStatement p = db.prepareStatement(sql);
        for (int i=0; i<args.length; i++) p.setObject(i+1,args[i]);
        return p;
    }
    private int actualizar(String sql, Object... args) throws SQLException {
        try (var p = preparar(sql,args)) { return p.executeUpdate(); }
    }
    private boolean contiene(String sql, Object... args) throws SQLException {
        try (var p = preparar(sql,args); var r = p.executeQuery()) { return r.next(); }
    }
    boolean existe(String n) throws SQLException {
        return contiene("SELECT 1 FROM cuenta WHERE nombre=?", n);
    }
    private byte[] derivar(String clave, byte[] sal) {
        var spec = new PBEKeySpec(clave.toCharArray(), sal, 210000, 256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        catch (GeneralSecurityException e) { throw new IllegalStateException(e); }
        finally { spec.clearPassword(); }
    }
    void crear(String n, String clave) throws SQLException {
        byte[] sal = azar.generateSeed(16);
        actualizar("INSERT INTO cuenta VALUES(?,?,?)", n,sal,derivar(clave,sal));
    }
    void clave(String n, String clave) throws SQLException {
        byte[] sal = azar.generateSeed(16);
        actualizar("UPDATE cuenta SET sal=?, hash=? WHERE nombre=?",sal,derivar(clave,sal),n);
    }
    boolean validar(String n, String clave) throws SQLException {
        try (var p=preparar("SELECT sal,hash FROM cuenta WHERE nombre=?",n); var r=p.executeQuery()) {
            return r.next() && MessageDigest.isEqual(r.getBytes(2),derivar(clave,r.getBytes(1)));
        }
    }
    private String[] par(String x, String y) {
        return x.compareTo(y)<0 ? new String[]{x,y} : new String[]{y,x};
    }
    boolean amigos(String x,String y) throws SQLException {
        var p=par(x,y);
        return contiene("SELECT 1 FROM amistad WHERE a=? AND b=?",p[0],p[1]);
    }
    private void vincular(String x,String y) throws SQLException {
        var p=par(x,y);
        actualizar("INSERT INTO amistad VALUES(?,?)",p[0],p[1]);
    }
    boolean pendiente(String x,String y) throws SQLException {
        return contiene("SELECT 1 FROM solicitud WHERE origen=? AND destino=?",x,y);
    }
    List<String> pendientes(String n) throws SQLException {
        List<String> lista=new ArrayList<>();
        try (var p=preparar("SELECT origen FROM solicitud WHERE destino=? ORDER BY origen",n);
             var r=p.executeQuery()) { while(r.next()) lista.add(r.getString(1)); }
        return lista;
    }
    void solicitar(String x,String y) throws SQLException { actualizar("INSERT INTO solicitud VALUES(?,?)",x,y); }
    void resolver(String x,String y,boolean aceptar) throws SQLException {
        transaccion(() -> {
            actualizar("DELETE FROM solicitud WHERE origen=? AND destino=?",x,y);
            if (aceptar) vincular(x,y);
        });
    }
    interface Operacion { void ejecutar() throws SQLException; }
    private void transaccion(Operacion op) throws SQLException {
        db.setAutoCommit(false);
        try { op.ejecutar(); db.commit(); }
        catch (SQLException | RuntimeException e) { db.rollback(); throw e; }
        finally { db.setAutoCommit(true); }
    }
}
