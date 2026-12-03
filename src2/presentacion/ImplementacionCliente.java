package presentacion;

import negocio.rmi.InterfazCliente;
import negocio.rmi.InterfazServidor;
import negocio.rmi.InterfazServidor.Acceso;
import negocio.rmi.InterfazServidor.Vista;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.rmi.server.UnicastRemoteObject;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

/** Mantiene la interfaz Swing de la sesión y actúa como buzón RMI del usuario. */
public final class ImplementacionCliente implements InterfazCliente {
    private final InterfazServidor servidor;
    private final String usuario;
    private final ExecutorService operacionesRemotas = Executors.newSingleThreadExecutor();

    private final JFrame ventana = new JFrame("Mensajería RMI");
    private final JList<String> listaContactos = new JList<>();
    private final JTextArea conversacion = new JTextArea();
    private final JTextArea avisos = new JTextArea(4, 32);
    private final JTextField campoMensaje = new JTextField();
    private final JButton botonEnviar = new JButton("Enviar");
    private final JButton botonSolicitudes = new JButton("Solicitudes (0)");

    // El historial dura lo que dura la sesión y se actualiza en el hilo de Swing.
    private final Map<String, StringBuilder> historial = new HashMap<>();
    private UUID idSesion;
    private Vista vistaActual;
    private volatile boolean cerrado;

    private ImplementacionCliente(InterfazServidor servidor, String usuario) {
        this.servidor = servidor;
        this.usuario = usuario;
    }

    // Acceso y ventana principal

    static void acceso(InterfazServidor servidor, int puertoBuzon) {
        var campoUsuario = new JTextField(16);
        var campoClave = new JPasswordField(16);
        Object[] campos = {"Usuario", campoUsuario, "Clave", campoClave};
        Object[] opciones = {"Entrar", "Registrarme", "Cancelar"};

        int opcion = JOptionPane.showOptionDialog(null, campos, "Acceso",
                JOptionPane.DEFAULT_OPTION, JOptionPane.PLAIN_MESSAGE, null, opciones, opciones[0]);
        if (opcion == JOptionPane.CLOSED_OPTION || opcion == opciones.length - 1) {
            return;
        }

        String nombre = campoUsuario.getText().strip();
        String clave = new String(campoClave.getPassword());
        boolean registrar = opcion == 1;
        var cliente = new ImplementacionCliente(servidor, nombre);
        new Thread(() -> cliente.iniciarSesion(clave, puertoBuzon, registrar), "acceso").start();
    }

    private void iniciarSesion(String clave, int puertoBuzon, boolean registrar) {
        InterfazCliente buzon = null;
        try {
            if (registrar) {
                servidor.registrar(usuario, clave);
            }
            // El servidor comparte esta referencia con los amigos que pueden escribir al usuario.
            buzon = (InterfazCliente) UnicastRemoteObject.exportObject(this, puertoBuzon);
            Acceso acceso = servidor.entrar(usuario, clave, buzon);
            SwingUtilities.invokeLater(() -> abrirVentana(acceso));
        } catch (Exception e) {
            if (buzon != null) {
                try {
                    UnicastRemoteObject.unexportObject(this, true);
                } catch (Exception ignored) {
                    // El fallo principal se muestra en el diálogo de acceso.
                }
            }
            SwingUtilities.invokeLater(() -> {
                JOptionPane.showMessageDialog(null, e.getMessage());
                acceso(servidor, puertoBuzon);
            });
        }
    }

    private void abrirVentana(Acceso acceso) {
        idSesion = acceso.sesion();
        vistaActual = acceso.inicial();

        ventana.setTitle(usuario + " · Mensajería RMI");
        ventana.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        ventana.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent evento) {
                cerrarSesion();
            }
        });

        ventana.add(crearBarraAcciones(), BorderLayout.NORTH);
        ventana.add(crearPanelConversacion(), BorderLayout.CENTER);
        ventana.add(crearPanelEscritura(), BorderLayout.SOUTH);
        actualizarVista(vistaActual);

        ventana.setSize(720, 460);
        ventana.setLocationByPlatform(true);
        ventana.setVisible(true);
        new Thread(this::escucharAvisos, "presencia").start();
    }

    private JPanel crearBarraAcciones() {
        var barra = new JPanel(new FlowLayout(FlowLayout.LEFT));
        var botonAnadir = new JButton("Añadir amigo");
        var botonCambiarClave = new JButton("Cambiar clave");
        var botonDesconectar = new JButton("Desconectar");

        botonAnadir.addActionListener(evento -> solicitarAmistad());
        botonSolicitudes.addActionListener(evento -> responderSolicitud());
        botonCambiarClave.addActionListener(evento -> cambiarClave());
        botonDesconectar.addActionListener(evento -> cerrarSesion());

        barra.add(botonAnadir);
        barra.add(botonSolicitudes);
        barra.add(botonCambiarClave);
        barra.add(botonDesconectar);
        return barra;
    }

    private JSplitPane crearPanelConversacion() {
        listaContactos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        listaContactos.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> lista, Object contacto, int indice,
                    boolean seleccionado, boolean conFoco) {
                boolean enLinea = vistaActual.contactos().containsKey(contacto);
                String etiqueta = contacto + (enLinea ? " · en línea" : " · desconectado");
                return super.getListCellRendererComponent(lista, etiqueta, indice, seleccionado, conFoco);
            }
        });
        listaContactos.addListSelectionListener(evento -> mostrarConversacionSeleccionada());

        conversacion.setEditable(false);
        conversacion.setLineWrap(true);
        conversacion.setWrapStyleWord(true);

        var panel = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new JScrollPane(listaContactos), new JScrollPane(conversacion));
        panel.setDividerLocation(195);
        return panel;
    }

    private JPanel crearPanelEscritura() {
        campoMensaje.addActionListener(evento -> enviarMensaje());
        botonEnviar.addActionListener(evento -> enviarMensaje());

        var filaMensaje = new JPanel(new BorderLayout());
        filaMensaje.add(campoMensaje, BorderLayout.CENTER);
        filaMensaje.add(botonEnviar, BorderLayout.EAST);

        avisos.setEditable(false);
        var panel = new JPanel(new BorderLayout());
        panel.add(filaMensaje, BorderLayout.NORTH);
        panel.add(new JScrollPane(avisos), BorderLayout.CENTER);
        return panel;
    }

    // Mensajes e historial

    /** Lleva al hilo de Swing los mensajes que llegan por RMI. */
    @Override
    public void recibir(String emisor, String mensaje) {
        SwingUtilities.invokeLater(() -> {
            agregarAlHistorial(emisor, emisor, mensaje);
            if (!emisor.equals(listaContactos.getSelectedValue())) {
                mostrarAviso("Mensaje de " + emisor + ".");
            }
        });
    }

    private void enviarMensaje() {
        String contacto = listaContactos.getSelectedValue();
        String mensaje = campoMensaje.getText().strip();
        if (contacto == null || mensaje.isEmpty()) {
            return;
        }

        InterfazCliente buzonDestino = vistaActual.contactos().get(contacto);
        if (buzonDestino == null) {
            return;
        }

        campoMensaje.setText("");
        ejecutarEnSegundoPlano(() -> {
            buzonDestino.recibir(usuario, mensaje);
            SwingUtilities.invokeLater(() -> agregarAlHistorial(contacto, "Yo", mensaje));
        });
    }

    private void agregarAlHistorial(String contacto, String emisor, String mensaje) {
        historial.computeIfAbsent(contacto, nombre -> new StringBuilder())
                .append(emisor).append(" › ").append(mensaje).append('\n');
        if (contacto.equals(listaContactos.getSelectedValue())) {
            mostrarConversacionSeleccionada();
        }
    }

    private void mostrarConversacionSeleccionada() {
        String contacto = listaContactos.getSelectedValue();
        StringBuilder mensajes = historial.get(contacto);

        conversacion.setText(mensajes == null ? "" : mensajes.toString());
        conversacion.setCaretPosition(conversacion.getDocument().getLength());
        botonEnviar.setEnabled(contacto != null && vistaActual.contactos().containsKey(contacto));
    }

    // Acciones de cuenta y amistad

    private void solicitarAmistad() {
        String nombre = JOptionPane.showInputDialog(ventana, "Nombre del usuario");
        if (nombre == null) {
            return;
        }

        ejecutarEnSegundoPlano(() -> {
            servidor.solicitar(idSesion, nombre.strip());
            SwingUtilities.invokeLater(() -> mostrarAviso("Solicitud enviada a " + nombre + "."));
        });
    }

    private void responderSolicitud() {
        String origen = (String) JOptionPane.showInputDialog(ventana, "Selecciona quién te pide amistad",
                "Solicitudes", JOptionPane.QUESTION_MESSAGE, null, vistaActual.pendientes().toArray(), null);
        if (origen == null) {
            return;
        }

        int respuesta = JOptionPane.showConfirmDialog(ventana, "¿Aceptar la amistad de " + origen + "?",
                "Amistad", JOptionPane.YES_NO_CANCEL_OPTION);
        if (respuesta == JOptionPane.YES_OPTION || respuesta == JOptionPane.NO_OPTION) {
            boolean aceptar = respuesta == JOptionPane.YES_OPTION;
            ejecutarEnSegundoPlano(() -> servidor.responder(idSesion, origen, aceptar));
        }
    }

    private void cambiarClave() {
        var campoActual = new JPasswordField();
        var campoNuevo = new JPasswordField();
        Object[] campos = {"Clave actual", campoActual, "Clave nueva", campoNuevo};
        int respuesta = JOptionPane.showConfirmDialog(ventana, campos, "Cambiar clave",
                JOptionPane.OK_CANCEL_OPTION);
        if (respuesta != JOptionPane.OK_OPTION) {
            return;
        }

        String claveActual = new String(campoActual.getPassword());
        String claveNueva = new String(campoNuevo.getPassword());
        ejecutarEnSegundoPlano(() -> {
            servidor.cambiarClave(idSesion, claveActual, claveNueva);
            SwingUtilities.invokeLater(() -> mostrarAviso("Clave actualizada."));
        });
    }

    // Avisos del servidor y cierre de la sesión

    private void escucharAvisos() {
        try {
            while (!cerrado) {
                Vista nuevaVista = servidor.esperar(idSesion);
                if (nuevaVista != null) {
                    SwingUtilities.invokeLater(() -> actualizarVista(nuevaVista));
                }
            }
        } catch (Exception e) {
            if (!cerrado) {
                SwingUtilities.invokeLater(() ->
                        mostrarAviso("Directorio desconectado. Puedes seguir usando los contactos conocidos."));
            }
        }
    }

    private void actualizarVista(Vista nuevaVista) {
        vistaActual = nuevaVista;
        String contactoSeleccionado = listaContactos.getSelectedValue();

        // Conserva en la lista los chats de amigos que se han desconectado.
        var nombres = new TreeSet<>(nuevaVista.contactos().keySet());
        nombres.addAll(historial.keySet());
        listaContactos.setListData(nombres.toArray(String[]::new));
        if (contactoSeleccionado != null) {
            listaContactos.setSelectedValue(contactoSeleccionado, true);
        }
        if (listaContactos.getSelectedIndex() < 0 && !nombres.isEmpty()) {
            listaContactos.setSelectedIndex(0);
        }

        int totalSolicitudes = nuevaVista.pendientes().size();
        botonSolicitudes.setText("Solicitudes (" + totalSolicitudes + ")");
        botonSolicitudes.setEnabled(totalSolicitudes > 0);
        mostrarAviso(nuevaVista.aviso());
        mostrarConversacionSeleccionada();
    }

    private void mostrarAviso(String mensaje) {
        avisos.append(mensaje + "\n");
        avisos.setCaretPosition(avisos.getDocument().getLength());
    }

    private void cerrarSesion() {
        if (cerrado) {
            return;
        }
        cerrado = true;
        ventana.dispose();
        new Thread(() -> {
            try {
                servidor.salir(idSesion);
            } catch (Exception ignored) {
                // Se puede cerrar la aplicación aunque el directorio esté caído.
            } finally {
                operacionesRemotas.shutdownNow();
                System.exit(0);
            }
        }).start();
    }

    @FunctionalInterface
    private interface OperacionRemota {
        void ejecutar() throws Exception;
    }

    /** Ejecuta una llamada remota fuera del hilo de eventos de Swing. */
    private void ejecutarEnSegundoPlano(OperacionRemota operacion) {
        operacionesRemotas.submit(() -> {
            try {
                operacion.ejecutar();
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> mostrarAviso("Error: " + e.getMessage()));
            }
        });
    }
}
