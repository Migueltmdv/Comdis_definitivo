package chat;

import java.net.ServerSocket;
import java.nio.file.*;
import java.rmi.registry.LocateRegistry;
import java.rmi.server.UnicastRemoteObject;
import java.util.concurrent.TimeUnit;
import static chat.Api.*;

public class Prueba {
    static Process servidor;
    static Directorio d;
    static Path directorio;
    static Buzon objetoA=(n,t)->{}, objetoB=(n,t)->{if(!n.equals("ana") || !t.equals("hola")) throw new AssertionError();};
    static Buzon a,b;
    static void arrancar(Modo modo) throws Exception {
        int puerto;
        try(var socket=new ServerSocket(0)){ puerto=socket.getLocalPort(); }
        servidor=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java").toString(),
            "-Djava.rmi.server.hostname=127.0.0.1","-cp",System.getProperty("java.class.path"),
            "chat.Servidor",modo.name(),""+puerto,directorio.resolve(modo.name()).toString()).inheritIO().start();
        for(int i=0;i<100 && servidor.isAlive();i++) {
            try { d=(Directorio)LocateRegistry.getRegistry("127.0.0.1",puerto).lookup("Chat"); return; }
            catch(java.rmi.RemoteException | java.rmi.NotBoundException e){ Thread.sleep(100); }
        }
        throw new AssertionError("El servidor no arrancó");
    }
    static void parar() throws Exception {
        servidor.destroy();
        if(!servidor.waitFor(5,TimeUnit.SECONDS)){servidor.destroyForcibly(); servidor.waitFor();}
    }
    static void comprobar(boolean ok){ if(!ok) throw new AssertionError(); }
    interface Accion {void ejecutar() throws Exception;}
    static void denegado(Accion op) throws Exception {
        try {op.ejecutar();} catch(Aviso e){return;}
        throw new AssertionError("Operación aceptada por error");
    }
    public static void main(String[] args) throws Exception {
        directorio=Files.createTempDirectory("prueba-chat-");
        try {
            a=(Buzon)UnicastRemoteObject.exportObject(objetoA,0);
            b=(Buzon)UnicastRemoteObject.exportObject(objetoB,0);
            arrancar(Modo.LIBRE);
            var ana=d.entrar("ana","",a);
            var bruno=d.entrar("bruno","",b);
            comprobar(bruno.inicial().contactos().containsKey("ana"));
            Buzon remoto=d.esperar(ana.sesion()).contactos().get("bruno");
            denegado(()->d.entrar("ana","",a));
            d.salir(bruno.sesion());
            comprobar(d.esperar(ana.sesion()).contactos().isEmpty());
            d.entrar("bruno","",b);
            remoto=d.esperar(ana.sesion()).contactos().get("bruno");
            parar();
            remoto.recibir("ana","hola");
            System.out.println("OK libre y envío directo con servidor detenido");
            arrancar(Modo.ESTATICO);
            var s=d.entrar("ana","practica123",a);
            var carla=d.entrar("carla","practica123",b);
            comprobar(carla.inicial().contactos().isEmpty());
            var medio=d.entrar("bruno","practica123",b);
            comprobar(medio.inicial().contactos().size()==2);
            comprobar(d.esperar(s.sesion()).contactos().keySet().equals(java.util.Set.of("bruno")));
            d.cambiarClave(s.sesion(),"practica123","nueva123");
            d.salir(s.sesion()); parar();
            arrancar(Modo.ESTATICO);
            denegado(()->d.entrar("ana","practica123",a));
            d.entrar("ana","nueva123",a); parar();
            System.out.println("OK grupos estáticos y cambio persistente de clave");
            arrancar(Modo.DINAMICO);
            d.registrar("ana","secreto"); d.registrar("bruno","secreto");
            var x=d.entrar("ana","secreto",a);
            d.solicitar(x.sesion(),"bruno");
            denegado(()->d.solicitar(x.sesion(),"bruno"));
            parar(); arrancar(Modo.DINAMICO);
            var y=d.entrar("bruno","secreto",b);
            comprobar(y.inicial().pendientes().equals(java.util.List.of("ana")));
            var z=d.entrar("ana","secreto",a);
            comprobar(z.inicial().contactos().isEmpty());
            d.responder(y.sesion(),"ana",false);
            comprobar(d.esperar(y.sesion()).pendientes().isEmpty());
            comprobar(d.esperar(z.sesion()).contactos().isEmpty());
            d.solicitar(z.sesion(),"bruno");
            comprobar(d.esperar(y.sesion()).pendientes().contains("ana"));
            d.responder(y.sesion(),"ana",true);
            comprobar(d.esperar(y.sesion()).contactos().containsKey("ana"));
            comprobar(d.esperar(z.sesion()).contactos().containsKey("bruno"));
            parar(); arrancar(Modo.DINAMICO);
            d.entrar("ana","secreto",a);
            comprobar(d.entrar("bruno","secreto",b).inicial().contactos().containsKey("ana"));
            System.out.println("OK solicitudes offline, rechazo, aceptación y amistad persistente");
        } finally {
            if(servidor!=null && servidor.isAlive()) parar();
            UnicastRemoteObject.unexportObject(objetoA,true);
            UnicastRemoteObject.unexportObject(objetoB,true);
            try(var archivos=Files.walk(directorio)){
                for(var archivo:archivos.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(archivo);
            }
        }
    }
}
