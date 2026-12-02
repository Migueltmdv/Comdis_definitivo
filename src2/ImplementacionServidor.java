import java.rmi.*;
import java.sql.SQLException;
import java.util.*;
import java.util.concurrent.*;

public final class ImplementacionServidor implements InterfazServidor {
    private static final class Sesion {
        final UUID id = UUID.randomUUID();
        final String nombre;
        final InterfazCliente buzon;
        final Deque<Vista> eventos = new ArrayDeque<>();
        long actividad = System.nanoTime();
        Sesion(String nombre, InterfazCliente buzon) { this.nombre=nombre; this.buzon=buzon; }
    }
    private final Map<UUID,Sesion> sesiones = new HashMap<>();
    private final Map<String,Sesion> presentes = new HashMap<>();
    private final DAOServidor db;
    ImplementacionServidor(String ruta) throws SQLException {
        db=new DAOServidor(ruta);
    }
    private static void exigir(boolean ok,String mensaje) throws Aviso {
        if (!ok) throw new Aviso(mensaje);
    }
    private static void nombre(String n) throws Aviso {
        exigir(n!=null && n.matches("[a-zA-Z0-9_]{1,24}"),"Usa de 1 a 24 letras ASCII, números o guiones bajos.");
    }
    private static void clave(String c) throws Aviso {
        exigir(c!=null && c.length()>=6 && c.length()<=128,"La clave debe tener entre 6 y 128 caracteres.");
    }
    private RemoteException fallo(SQLException e) {
        e.printStackTrace();
        return new RemoteException("Error de base de datos en el servidor.");
    }
    public synchronized void registrar(String n,String c) throws Aviso,RemoteException {
        nombre(n); clave(c);
        try { exigir(!db.existe(n),"Nombre ocupado."); db.crear(n,c); }
        catch(SQLException e) { throw fallo(e); }
    }
    private boolean visibles(String a,String b) throws SQLException {
        return !a.equals(b) && db.amigos(a,b);
    }
    private Vista vista(Sesion s,String aviso) throws SQLException {
        var mapa=new TreeMap<String,InterfazCliente>();
        for (Sesion otro:presentes.values())
            if (visibles(s.nombre,otro.nombre)) mapa.put(otro.nombre,otro.buzon);
        return new Vista(mapa,db.pendientes(s.nombre),aviso);
    }
    private void avisar(Sesion s,String mensaje) throws SQLException {
        if (s!=null) {
            s.eventos.add(vista(s,mensaje));
            notifyAll();
        }
    }
    private void presencia(String n,String texto) throws SQLException {
        for (Sesion otro:presentes.values())
            if (visibles(n,otro.nombre)) avisar(otro,n+texto);
    }
    public synchronized Acceso entrar(String n,String c,InterfazCliente b) throws Aviso,RemoteException {
        nombre(n); exigir(b!=null,"Falta el buzón.");
        try {
            exigir(c!=null && db.validar(n,c),"Usuario o clave incorrectos.");
            exigir(!presentes.containsKey(n),"El usuario ya está conectado.");
            var s=new Sesion(n,b);
            var inicial=vista(s,"Sesión iniciada.");
            presentes.put(n,s); sesiones.put(s.id,s);
            presencia(n," se ha conectado.");
            return new Acceso(s.id,inicial);
        } catch(SQLException e) { throw fallo(e); }
    }
    private Sesion sesion(UUID id) throws Aviso {
        var s=sesiones.get(id);
        exigir(s!=null,"La sesión ha terminado.");
        s.actividad=System.nanoTime();
        return s;
    }
    public synchronized Vista esperar(UUID id) throws Aviso,RemoteException {
        var s=sesion(id);
        long fin=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(s.eventos.isEmpty() && sesiones.containsKey(id)) {
            long queda=fin-System.nanoTime();
            if(queda<=0) break;
            try { TimeUnit.NANOSECONDS.timedWait(this,queda); }
            catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new RemoteException("Espera interrumpida."); }
        }
        sesion(id);
        return s.eventos.poll();
    }
    private void retirar(Sesion s) throws SQLException {
        sesiones.remove(s.id); presentes.remove(s.nombre);
        notifyAll();
        presencia(s.nombre," se ha desconectado.");
    }
    public synchronized void salir(UUID id) throws Aviso,RemoteException {
        try { retirar(sesion(id)); } catch(SQLException e) { throw fallo(e); }
    }
    synchronized void caducar() {
        for (Sesion s:List.copyOf(sesiones.values()))
            if(System.nanoTime()-s.actividad>TimeUnit.SECONDS.toNanos(30))
                try { retirar(s); } catch(SQLException e) { e.printStackTrace(); }
    }
    public synchronized void cambiarClave(UUID id,String actual,String nueva) throws Aviso,RemoteException {
        var n=sesion(id).nombre;
        clave(nueva);
        try { exigir(actual!=null && db.validar(n,actual),"Clave actual incorrecta."); db.clave(n,nueva); }
        catch(SQLException e) { throw fallo(e); }
    }
    public synchronized void solicitar(UUID id,String destino) throws Aviso,RemoteException {
        var n=sesion(id).nombre;
        nombre(destino);
        try {
            exigir(!n.equals(destino),"No puedes solicitarte amistad.");
            exigir(db.existe(destino),"Usuario desconocido.");
            exigir(!db.amigos(n,destino),"Ya sois amigos.");
            exigir(!db.pendiente(n,destino),"La solicitud ya está pendiente.");
            exigir(!db.pendiente(destino,n),"Ya tienes una solicitud de ese usuario.");
            db.solicitar(n,destino);
            avisar(presentes.get(destino),"Solicitud de amistad de "+n+".");
        } catch(SQLException e) { throw fallo(e); }
    }
    public synchronized void responder(UUID id,String origen,boolean aceptar) throws Aviso,RemoteException {
        var s=sesion(id);
        try {
            exigir(db.pendiente(origen,s.nombre),"Esa solicitud ya no está pendiente.");
            db.resolver(origen,s.nombre,aceptar);
            avisar(s,(aceptar?"Amistad aceptada con ":"Solicitud rechazada de ")+origen+".");
            avisar(presentes.get(origen),s.nombre+(aceptar?" ha aceptado":" ha rechazado")+" tu solicitud.");
        } catch(SQLException e) { throw fallo(e); }
    }
}
