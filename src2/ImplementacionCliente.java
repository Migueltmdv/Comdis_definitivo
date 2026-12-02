import java.awt.*;
import java.awt.event.*;
import java.rmi.server.UnicastRemoteObject;
import java.util.*;
import java.util.concurrent.*;
import javax.swing.*;

public final class ImplementacionCliente implements InterfazCliente {
    private final JFrame ventana=new JFrame("Mensajería RMI");
    private final JList<String> contactos=new JList<>();
    private final JTextArea charla=new JTextArea(), avisos=new JTextArea(4,32);
    private final JTextField texto=new JTextField();
    private final JButton enviar=new JButton("Enviar"), pendientes=new JButton("Solicitudes (0)");
    private final Map<String,StringBuilder> historial=new HashMap<>();
    private final ExecutorService tareas=Executors.newSingleThreadExecutor();
    private final InterfazServidor servidor;
    private final String usuario;
    private UUID sesion;
    private InterfazServidor.Vista vista;
    private volatile boolean cerrado;
    private ImplementacionCliente(InterfazServidor servidor,String usuario) {
        this.servidor=servidor; this.usuario=usuario;
    }
    @Override
    public void recibir(String de,String mensaje) {
        SwingUtilities.invokeLater(() -> {
            agregar(de,de,mensaje);
            if(!de.equals(contactos.getSelectedValue())) aviso("Mensaje de "+de+".");
        });
    }
    private void aviso(String mensaje) { avisos.append(mensaje+"\n"); avisos.setCaretPosition(avisos.getDocument().getLength()); }
    private void agregar(String contacto,String de,String mensaje) {
        historial.computeIfAbsent(contacto,k->new StringBuilder()).append(de).append(" › ").append(mensaje).append('\n');
        if(contacto.equals(contactos.getSelectedValue())) mostrar();
    }
    private void mostrar() {
        String n=contactos.getSelectedValue();
        charla.setText(historial.getOrDefault(n,new StringBuilder()).toString());
        charla.setCaretPosition(charla.getDocument().getLength());
        enviar.setEnabled(n!=null && vista.contactos().containsKey(n));
    }
    private void actualizar(InterfazServidor.Vista v) {
        vista=v;
        String anterior=contactos.getSelectedValue();
        var nombres=new TreeSet<>(v.contactos().keySet());
        nombres.addAll(historial.keySet());
        contactos.setListData(nombres.toArray(String[]::new));
        if(anterior!=null) contactos.setSelectedValue(anterior,true);
        if(contactos.getSelectedIndex()<0 && !nombres.isEmpty()) contactos.setSelectedIndex(0);
        pendientes.setText("Solicitudes ("+v.pendientes().size()+")");
        pendientes.setEnabled(!v.pendientes().isEmpty());
        aviso(v.aviso()); mostrar();
    }
    interface Trabajo { void ejecutar() throws Exception; }
    private void trabajar(Trabajo t) {
        tareas.submit(() -> {
            try { t.ejecutar(); }
            catch(Exception e) { SwingUtilities.invokeLater(()->aviso("Error: "+e.getMessage())); }
        });
    }
    private void enviar() {
        String n=contactos.getSelectedValue(), mensaje=texto.getText().strip();
        InterfazCliente destino=vista.contactos().get(n==null?"":n);
        if(destino==null || mensaje.isEmpty()) return;
        texto.setText("");
        trabajar(()->{
            destino.recibir(usuario,mensaje);
            SwingUtilities.invokeLater(()->agregar(n,"Yo",mensaje));
        });
    }
    private void solicitudes() {
        String n=(String)JOptionPane.showInputDialog(ventana,"Selecciona quién te pide amistad","Solicitudes",
            JOptionPane.QUESTION_MESSAGE,null,vista.pendientes().toArray(),null);
        if(n==null) return;
        int r=JOptionPane.showConfirmDialog(ventana,"¿Aceptar la amistad de "+n+"?","Amistad",JOptionPane.YES_NO_CANCEL_OPTION);
        if(r==0 || r==1) trabajar(()->servidor.responder(sesion,n,r==0));
    }
    private void clave() {
        var actual=new JPasswordField(); var nueva=new JPasswordField();
        if(JOptionPane.showConfirmDialog(ventana,new Object[]{"Clave actual",actual,"Clave nueva",nueva},
            "Cambiar clave",JOptionPane.OK_CANCEL_OPTION)!=0) return;
        String a=new String(actual.getPassword()), b=new String(nueva.getPassword());
        trabajar(()->{ servidor.cambiarClave(sesion,a,b); SwingUtilities.invokeLater(()->aviso("Clave actualizada.")); });
    }
    private void abrir(InterfazServidor.Acceso acceso) {
        sesion=acceso.sesion(); vista=acceso.inicial();
        ventana.setTitle(usuario+" · Mensajería RMI");
        ventana.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        ventana.addWindowListener(new WindowAdapter(){ public void windowClosing(WindowEvent e){ cerrar(); } });
        var barra=new JPanel(new FlowLayout(FlowLayout.LEFT));
        var pedir=new JButton("Añadir amigo");
        pedir.addActionListener(e->{
            String n=JOptionPane.showInputDialog(ventana,"Nombre del usuario");
            if(n!=null) trabajar(()->{ servidor.solicitar(sesion,n.strip()); SwingUtilities.invokeLater(()->aviso("Solicitud enviada a "+n+".")); });
        });
        pendientes.addActionListener(e->solicitudes()); barra.add(pedir); barra.add(pendientes);
        var b=new JButton("Cambiar clave"); b.addActionListener(e->clave()); barra.add(b);
        var salir=new JButton("Desconectar"); salir.addActionListener(e->cerrar()); barra.add(salir);
        ventana.add(barra,BorderLayout.NORTH);
        contactos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        contactos.setCellRenderer(new DefaultListCellRenderer(){
            public Component getListCellRendererComponent(JList<?> l,Object v,int i,boolean sel,boolean foco) {
                return super.getListCellRendererComponent(l,v+(vista.contactos().containsKey(v)?" · en línea":" · desconectado"),i,sel,foco);
            }
        });
        contactos.addListSelectionListener(e->mostrar());
        charla.setEditable(false); charla.setLineWrap(true); charla.setWrapStyleWord(true); avisos.setEditable(false);
        var division=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,new JScrollPane(contactos),new JScrollPane(charla));
        division.setDividerLocation(195); ventana.add(division);
        var abajo=new JPanel(new BorderLayout()); var escribir=new JPanel(new BorderLayout());
        enviar.addActionListener(e->enviar()); texto.addActionListener(e->enviar());
        escribir.add(texto); escribir.add(enviar,BorderLayout.EAST); abajo.add(escribir,BorderLayout.NORTH);
        abajo.add(new JScrollPane(avisos)); ventana.add(abajo,BorderLayout.SOUTH);
        actualizar(vista);
        ventana.setSize(720,460); ventana.setLocationByPlatform(true); ventana.setVisible(true);
        new Thread(this::escuchar,"presencia").start();
    }
    private void escuchar() {
        try {
            while(!cerrado) {
                var v=servidor.esperar(sesion);
                if(v!=null) SwingUtilities.invokeLater(()->actualizar(v));
            }
        } catch(Exception e) {
            if(!cerrado) SwingUtilities.invokeLater(()->aviso("Directorio desconectado. Puedes seguir usando los contactos conocidos."));
        }
    }
    private void cerrar() {
        if(cerrado) return;
        cerrado=true; ventana.dispose();
        new Thread(()->{
            try { servidor.salir(sesion); } catch(Exception ignored) {}
            finally { tareas.shutdownNow(); System.exit(0); }
        }).start();
    }
    static void acceso(InterfazServidor d,int puertoBuzon) {
        var n=new JTextField(16); var c=new JPasswordField(16);
        Object[] campos=new Object[]{"Usuario",n,"Clave",c};
        Object[] opciones=new Object[]{"Entrar","Registrarme","Cancelar"};
        int opcion=JOptionPane.showOptionDialog(null,campos,"Acceso",JOptionPane.DEFAULT_OPTION,
            JOptionPane.PLAIN_MESSAGE,null,opciones,opciones[0]);
        if(opcion<0 || opcion==opciones.length-1) return;
        String nombre=n.getText().strip(), clave=new String(c.getPassword());
        var cliente=new ImplementacionCliente(d,nombre);
        new Thread(()->{
            boolean exportado=false;
            try {
                if(opcion==1) d.registrar(nombre,clave);
                var stub=(InterfazCliente)UnicastRemoteObject.exportObject(cliente,puertoBuzon);
                exportado=true;
                var a=d.entrar(nombre,clave,stub);
                SwingUtilities.invokeLater(()->cliente.abrir(a));
            } catch(Exception e) {
                if(exportado) try { UnicastRemoteObject.unexportObject(cliente,true); } catch(Exception ignored) {}
                SwingUtilities.invokeLater(()->{ JOptionPane.showMessageDialog(null,e.getMessage()); acceso(d,puertoBuzon); });
            }
        },"acceso").start();
    }
}
