package presentacion;

import negocio.rmi.InterfazCliente;
import negocio.rmi.InterfazServidor;
import negocio.rmi.InterfazServidor.Acceso;
import negocio.rmi.InterfazServidor.Vista;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.rmi.server.UnicastRemoteObject;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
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
        JDialog ventanaAcceso = crearVentanaFormulario("Acceso", "Bienvenido de nuevo");

        var campoUsuario = crearCampoTexto("Usuario");
        var campoClave = crearCampoClave("Clave");

        JPanel formulario = crearPanelFormulario();
        agregarCampoFormulario(formulario, "Usuario", campoUsuario, 0);
        agregarCampoFormulario(formulario, "Clave", campoClave, 2);

        var botonEntrar = crearBotonPrimario("Entrar");
        var botonCancelar = crearBotonSecundario("Cancelar");
        var botonRegistro = crearEnlace("¿No tienes cuenta? Regístrate");

        botonEntrar.addActionListener(evento -> {
            String nombre = campoUsuario.getText().strip();
            String clave = new String(campoClave.getPassword());
            ventanaAcceso.dispose();
            var cliente = new ImplementacionCliente(servidor, nombre);
            new Thread(() -> cliente.iniciarSesion(clave, puertoBuzon, false), "acceso").start();
        });
        botonCancelar.addActionListener(evento -> ventanaAcceso.dispose());
        botonRegistro.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent evento) {
                ventanaAcceso.dispose();
                registro(servidor, puertoBuzon);
            }
        });

        ventanaAcceso.add(formulario, BorderLayout.CENTER);
        ventanaAcceso.add(crearPieFormulario(botonEntrar, botonCancelar, botonRegistro), BorderLayout.SOUTH);
        ventanaAcceso.getRootPane().setDefaultButton(botonEntrar);
        ventanaAcceso.setVisible(true);
    }

    static void registro(InterfazServidor servidor, int puertoBuzon) {
        JDialog ventanaRegistro = crearVentanaFormulario("Crear cuenta", "Únete a la mensajería");
        var campoUsuario = crearCampoTexto("Elige un usuario");
        var campoClave = crearCampoClave("Elige una clave");

        JPanel formulario = crearPanelFormulario();
        agregarCampoFormulario(formulario, "Usuario", campoUsuario, 0);
        agregarCampoFormulario(formulario, "Clave", campoClave, 2);

        var botonRegistrar = crearBotonPrimario("Registrarse");
        var botonCancelar = crearBotonSecundario("Cancelar");
        var botonAcceso = crearEnlace("Ya tienes cuenta? Inicia sesión");

        botonRegistrar.addActionListener(evento -> {
            String nombre = campoUsuario.getText().strip();
            String clave = new String(campoClave.getPassword());
            ventanaRegistro.dispose();
            var cliente = new ImplementacionCliente(servidor, nombre);
            new Thread(() -> cliente.iniciarSesion(clave, puertoBuzon, true), "registro").start();
        });
        botonCancelar.addActionListener(evento -> ventanaRegistro.dispose());
        botonAcceso.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent evento) {
                ventanaRegistro.dispose();
                acceso(servidor, puertoBuzon);
            }
        });

        ventanaRegistro.add(formulario, BorderLayout.CENTER);
        ventanaRegistro.add(crearPieFormulario(botonRegistrar, botonCancelar, botonAcceso), BorderLayout.SOUTH);
        ventanaRegistro.getRootPane().setDefaultButton(botonRegistrar);
        ventanaRegistro.setVisible(true);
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
                mostrarError("No se pudo iniciar sesión", e.getMessage());
                if (registrar) {
                    registro(servidor, puertoBuzon);
                } else {
                    acceso(servidor, puertoBuzon);
                }
            });
        }
    }

    private void abrirVentana(Acceso acceso) {
        idSesion = acceso.sesion();
        vistaActual = acceso.inicial();

        ventana.setTitle(usuario + " · Mensajería RMI");
        ventana.getContentPane().setBackground(new Color(248, 250, 252));
        ventana.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        ventana.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent evento) {
                cerrarSesion();
            }
        });

        ventana.add(crearBarraAcciones(), BorderLayout.NORTH);
        ventana.add(crearPanelConversacion(), BorderLayout.CENTER);
        ventana.add(crearPanelEscritura(), BorderLayout.SOUTH);
        actualizarVista(vistaActual);

        ventana.setSize(1400, 800);
        ventana.setMinimumSize(new Dimension(620, 400));
        ventana.setLocationByPlatform(true);
        ventana.setVisible(true);
        new Thread(this::escucharAvisos, "presencia").start();
    }

    private JPanel crearBarraAcciones() {
        var barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 10));
        barra.setBackground(new Color(30, 41, 59));
        barra.setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));

        var botonAnadir = crearBotonVentana("Añadir amigo", new Color(37, 99, 235));
        var botoncambiarClave = crearBotonVentana("Cambiar clave", new Color(71, 85, 105));
        var botonDesconectar = crearBotonVentana("Desconectar", new Color(220, 38, 38));

        botonAnadir.addActionListener(evento -> solicitarAmistad());
        botonSolicitudes.setFont(new Font("SansSerif", Font.BOLD, 12));
        botonSolicitudes.setBackground(new Color(245, 158, 11));
        botonSolicitudes.setForeground(Color.WHITE);
        botonSolicitudes.setFocusPainted(false);
        botonSolicitudes.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        botonSolicitudes.addActionListener(evento -> responderSolicitud());
        botoncambiarClave.addActionListener(evento -> cambiarClave());
        botonDesconectar.addActionListener(evento -> cerrarSesion());

        barra.add(botonAnadir);
        barra.add(botonSolicitudes);
        barra.add(botoncambiarClave);
        barra.add(botonDesconectar);
        return barra;
    }

    private JButton crearBotonVentana(String texto, Color color) {
        var boton = new JButton(texto);
        boton.setFont(new Font("SansSerif", Font.BOLD, 12));
        boton.setForeground(Color.WHITE);
        boton.setBackground(color);
        boton.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        boton.setFocusPainted(false);
        boton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        aplicarHover(boton, color);
        return boton;
    }

    private JSplitPane crearPanelConversacion() {
        listaContactos.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        listaContactos.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> lista, Object contacto, int indice,
                    boolean seleccionado, boolean conFoco) {
                boolean enLinea = vistaActual.contactos().get(contacto) != null;
                String etiqueta = contacto + (enLinea ? " · en línea" : " · desconectado");
                return super.getListCellRendererComponent(lista, etiqueta, indice, seleccionado, conFoco);
            }
        });
        listaContactos.addListSelectionListener(evento -> mostrarConversacionSeleccionada());
        listaContactos.setFont(new Font("SansSerif", Font.PLAIN, 14));
        listaContactos.setBackground(Color.WHITE);
        listaContactos.setFixedCellHeight(38);

        conversacion.setEditable(false);
        conversacion.setLineWrap(true);
        conversacion.setWrapStyleWord(true);
        conversacion.setFont(new Font("SansSerif", Font.PLAIN, 14));
        conversacion.setBackground(new Color(248, 250, 252));
        conversacion.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));

        var panel = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new JScrollPane(listaContactos), new JScrollPane(conversacion));
        panel.setDividerLocation(195);
        panel.setDividerSize(6);
        panel.setBorder(BorderFactory.createEmptyBorder());
        return panel;
    }

    private JPanel crearPanelEscritura() {
        campoMensaje.addActionListener(evento -> enviarMensaje());
        campoMensaje.setFont(new Font("SansSerif", Font.PLAIN, 14));
        campoMensaje.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1, true),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        botonEnviar.setFont(new Font("SansSerif", Font.BOLD, 13));
        botonEnviar.setForeground(Color.WHITE);
        botonEnviar.setBackground(new Color(37, 99, 235));
        botonEnviar.setBorder(BorderFactory.createEmptyBorder(9, 16, 9, 16));
        botonEnviar.setFocusPainted(false);
        botonEnviar.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        botonEnviar.addActionListener(evento -> enviarMensaje());
        aplicarHover(botonEnviar, botonEnviar.getBackground());

        var filaMensaje = new JPanel(new BorderLayout(8, 0));
        filaMensaje.setBackground(new Color(241, 245, 249));
        filaMensaje.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        filaMensaje.add(campoMensaje, BorderLayout.CENTER);
        filaMensaje.add(botonEnviar, BorderLayout.EAST);

        avisos.setEditable(false);
        avisos.setFont(new Font("SansSerif", Font.PLAIN, 12));
        avisos.setForeground(new Color(71, 85, 105));
        avisos.setBackground(new Color(248, 250, 252));
        avisos.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        var scrollAvisos = new JScrollPane(avisos);
        scrollAvisos.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, new Color(226, 232, 240)));

        var panel = new JPanel(new BorderLayout());
        panel.setBackground(new Color(241, 245, 249));
        panel.add(filaMensaje, BorderLayout.NORTH);
        panel.add(scrollAvisos, BorderLayout.CENTER);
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
        botonEnviar.setEnabled(contacto != null && vistaActual.contactos().get(contacto) != null);
    }

    // Acciones de cuenta y amistad

    private void solicitarAmistad() {
        JDialog dialogo = crearVentanaFormulario("Añadir amigo", "Envía una solicitud de amistad");
        var campoNombre = crearCampoTexto("Nombre del usuario");

        JPanel formulario = crearPanelFormulario();
        agregarCampoFormulario(formulario, "Usuario", campoNombre, 0);

        var botonEnviar = crearBotonPrimario("Enviar solicitud");
        var botonCancelar = crearBotonSecundario("Cancelar");

        botonEnviar.addActionListener(evento -> {
            String nombre = campoNombre.getText().strip();
            if (nombre.isEmpty()) {
                campoNombre.requestFocusInWindow();
                return;
            }
            dialogo.dispose();
            ejecutarEnSegundoPlano(() -> {
                servidor.solicitar(idSesion, nombre);
                SwingUtilities.invokeLater(() -> mostrarAviso("Solicitud enviada a " + nombre + "."));
            });
        });
        botonCancelar.addActionListener(evento -> dialogo.dispose());

        dialogo.add(formulario, BorderLayout.CENTER);
        dialogo.add(crearPieFormulario(botonEnviar, botonCancelar), BorderLayout.SOUTH);
        dialogo.getRootPane().setDefaultButton(botonEnviar);
        dialogo.setVisible(true);
    }

    private void responderSolicitud() {
        if (vistaActual.pendientes().isEmpty()) {
            mostrarAviso("No tienes solicitudes de amistad pendientes.");
            return;
        }

        JDialog dialogo = crearVentanaFormulario("Solicitudes", "Gestiona tus solicitudes de amistad");
        var listaSolicitudes = new JList<>(vistaActual.pendientes().toArray(String[]::new));
        listaSolicitudes.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        listaSolicitudes.setSelectedIndex(0);
        listaSolicitudes.setFont(new Font("SansSerif", Font.PLAIN, 14));
        listaSolicitudes.setFixedCellHeight(36);
        listaSolicitudes.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));

        var scroll = new JScrollPane(listaSolicitudes);
        scroll.setBorder(BorderFactory.createLineBorder(new Color(203, 213, 225), 1, true));

        JPanel formulario = crearPanelFormulario();
        var restricciones = new GridBagConstraints();
        restricciones.gridx = 0;
        restricciones.gridy = 0;
        restricciones.weightx = 1;
        restricciones.fill = GridBagConstraints.HORIZONTAL;
        restricciones.insets = new Insets(0, 0, 8, 0);
        var etiqueta = new JLabel("Solicitudes pendientes");
        etiqueta.setFont(new Font("SansSerif", Font.BOLD, 13));
        etiqueta.setForeground(new Color(51, 65, 85));
        formulario.add(etiqueta, restricciones);

        restricciones.gridy = 1;
        restricciones.weighty = 1;
        restricciones.fill = GridBagConstraints.BOTH;
        formulario.add(scroll, restricciones);

        var botonAceptar = crearBotonPrimario("Aceptar");
        var botonRechazar = crearBotonVentana("Rechazar", new Color(220, 38, 38));
        var botonCerrar = crearBotonSecundario("Cerrar");

        botonAceptar.addActionListener(evento -> {
            String origen = listaSolicitudes.getSelectedValue();
            if (origen == null) {
                return;
            }
            dialogo.dispose();
            ejecutarEnSegundoPlano(() -> servidor.responder(idSesion, origen, true));
        });
        botonRechazar.addActionListener(evento -> {
            String origen = listaSolicitudes.getSelectedValue();
            if (origen == null) {
                return;
            }
            dialogo.dispose();
            ejecutarEnSegundoPlano(() -> servidor.responder(idSesion, origen, false));
        });
        botonCerrar.addActionListener(evento -> dialogo.dispose());

        dialogo.add(formulario, BorderLayout.CENTER);
        dialogo.add(crearPieFormulario(botonAceptar, botonRechazar, botonCerrar), BorderLayout.SOUTH);
        dialogo.getRootPane().setDefaultButton(botonAceptar);
        dialogo.setVisible(true);
    }

    private void cambiarClave() {
        JDialog dialogo = crearVentanaFormulario("Cambiar clave", "Cambia la clave de tu usuario");
        var campoActual = crearCampoClave("Clave actual");
        var campoNueva = crearCampoClave("Clave nueva");

        JPanel formulario = crearPanelFormulario();
        agregarCampoFormulario(formulario, "Clave actual", campoActual, 0);
        agregarCampoFormulario(formulario, "Clave nueva", campoNueva, 2);

        var botonGuardar = crearBotonPrimario("Guardar");
        var botonCancelar = crearBotonSecundario("Cancelar");

        botonGuardar.addActionListener(evento -> {
            String claveActual = new String(campoActual.getPassword());
            String claveNueva = new String(campoNueva.getPassword());
            dialogo.dispose();
            ejecutarEnSegundoPlano(() -> {
                servidor.cambiarClave(idSesion, claveActual, claveNueva);
                SwingUtilities.invokeLater(() -> mostrarAviso("Clave actualizada."));
            });
        });
        botonCancelar.addActionListener(evento -> dialogo.dispose());

        dialogo.add(formulario, BorderLayout.CENTER);
        dialogo.add(crearPieFormulario(botonGuardar, botonCancelar), BorderLayout.SOUTH);
        dialogo.getRootPane().setDefaultButton(botonGuardar);
        dialogo.setVisible(true);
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
        // botonSolicitudes.setEnabled(totalSolicitudes > 0);
        botonSolicitudes.setBackground(totalSolicitudes > 0 ? new Color(245, 180, 11) : new Color(245, 140, 11));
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
                SwingUtilities.invokeLater(() -> {
                    mostrarAviso("Error: " + e.getMessage());
                    mostrarError("Error de operación", e.getMessage());
                });
            }
        });
    }

    private static JDialog crearVentanaFormulario(String titulo, String subtitulo) {
        JDialog dialogo = new JDialog((JFrame) null, titulo, true);
        dialogo.setResizable(false);
        dialogo.setLayout(new BorderLayout());
        dialogo.getContentPane().setBackground(Color.WHITE);

        var cabecera = new JPanel(new BorderLayout());
        cabecera.setBackground(new Color(37, 99, 235));
        cabecera.setBorder(BorderFactory.createEmptyBorder(18, 24, 18, 24));

        var tituloLabel = new JLabel(titulo);
        tituloLabel.setForeground(Color.WHITE);
        tituloLabel.setFont(new Font("SansSerif", Font.BOLD, 20));
        var subtituloLabel = new JLabel(subtitulo);
        subtituloLabel.setForeground(new Color(219, 234, 254));
        subtituloLabel.setFont(new Font("SansSerif", Font.PLAIN, 12));

        cabecera.add(tituloLabel, BorderLayout.NORTH);
        cabecera.add(subtituloLabel, BorderLayout.SOUTH);
        dialogo.add(cabecera, BorderLayout.NORTH);
        dialogo.setSize(600, 500);
        dialogo.setLocationRelativeTo(null);
        return dialogo;
    }

    private static JPanel crearPanelFormulario() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createEmptyBorder(24, 32, 10, 32));
        return panel;
    }

    private static JTextField crearCampoTexto(String textoAyuda) {
        var campo = new JTextField(18);
        estiloCampo(campo);
        campo.setToolTipText(textoAyuda);
        return campo;
    }

    private static JPasswordField crearCampoClave(String textoAyuda) {
        var campo = new JPasswordField(18);
        estiloCampo(campo);
        campo.setToolTipText(textoAyuda);
        return campo;
    }

    private static void estiloCampo(JTextField campo) {
        campo.setFont(new Font("SansSerif", Font.PLAIN, 14));
        campo.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(203, 213, 225), 1, true),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        campo.setPreferredSize(new Dimension(260, 38));
    }

    private static void agregarCampoFormulario(JPanel panel, String etiqueta, JTextField campo, int fila) {
        var etiquetaLabel = new JLabel(etiqueta);
        etiquetaLabel.setFont(new Font("SansSerif", Font.BOLD, 13));
        etiquetaLabel.setForeground(new Color(51, 65, 85));

        var restricciones = new GridBagConstraints();
        restricciones.gridx = 0;
        restricciones.gridy = fila;
        restricciones.anchor = GridBagConstraints.WEST;
        restricciones.insets = new Insets(fila == 0 ? 0 : 12, 0, 6, 0);
        panel.add(etiquetaLabel, restricciones);

        restricciones.gridy = fila + 1;
        restricciones.insets = new Insets(0, 0, 0, 0);
        panel.add(campo, restricciones);
    }

    private static JButton crearBotonPrimario(String texto) {
        var boton = new JButton(texto);
        boton.setFont(new Font("SansSerif", Font.BOLD, 13));
        boton.setForeground(Color.WHITE);
        boton.setBackground(new Color(37, 99, 235));
        boton.setBorder(BorderFactory.createEmptyBorder(9, 18, 9, 18));
        boton.setFocusPainted(false);
        boton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        aplicarHover(boton, boton.getBackground());
        return boton;
    }

    private static JButton crearBotonSecundario(String texto) {
        var boton = new JButton(texto);
        boton.setFont(new Font("SansSerif", Font.PLAIN, 13));
        boton.setForeground(new Color(51, 65, 85));
        boton.setBackground(new Color(241, 245, 249));
        boton.setBorder(BorderFactory.createEmptyBorder(9, 18, 9, 18));
        boton.setFocusPainted(false);
        boton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        aplicarHover(boton, boton.getBackground());
        return boton;
    }

    private static JLabel crearEnlace(String texto) {
        var enlace = new JLabel("<html><u>" + texto + "</u></html>");
        enlace.setForeground(new Color(37, 99, 235));
        enlace.setFont(new Font("SansSerif", Font.PLAIN, 12));
        enlace.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return enlace;
    }

    private static JPanel crearPieFormulario(JButton botonPrincipal, JButton botonCancelar) {
        var pie = new JPanel(new BorderLayout());
        pie.setBackground(Color.WHITE);
        pie.setBorder(BorderFactory.createEmptyBorder(8, 32, 20, 32));

        var botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botones.setBackground(Color.WHITE);
        botones.add(botonCancelar);
        botones.add(botonPrincipal);

        pie.add(botones, BorderLayout.EAST);
        return pie;
    }

    private static JPanel crearPieFormulario(JButton botonPrincipal, JButton botonCancelar, JLabel enlace) {
        var pie = new JPanel(new BorderLayout());
        pie.setBackground(Color.WHITE);
        pie.setBorder(BorderFactory.createEmptyBorder(8, 32, 20, 32));

        var botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botones.setBackground(Color.WHITE);
        botones.add(botonCancelar);
        botones.add(botonPrincipal);

        pie.add(enlace, BorderLayout.WEST);
        pie.add(botones, BorderLayout.EAST);
        return pie;
    }

    private static JPanel crearPieFormulario(JButton botonAceptar, JButton botonRechazar, JButton botonCerrar) {
        var pie = new JPanel(new BorderLayout());
        pie.setBackground(Color.WHITE);
        pie.setBorder(BorderFactory.createEmptyBorder(8, 32, 20, 32));

        var botones = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        botones.setBackground(Color.WHITE);
        botones.add(botonCerrar);
        botones.add(botonRechazar);
        botones.add(botonAceptar);
        pie.add(botones, BorderLayout.EAST);
        return pie;
    }

    private static void aplicarHover(JButton boton, Color color) {
        boton.addMouseListener(new MouseAdapter() {
            private Color colorNormal;

            @Override
            public void mouseEntered(MouseEvent e) {
                if (!boton.isEnabled()) {
                    return;
                }
                colorNormal = boton.getBackground();
                boton.setBackground(mezclarColor(colorNormal, Color.WHITE, 0.12f));
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (colorNormal != null) {
                    boton.setBackground(colorNormal);
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                if (boton.isEnabled()) {
                    boton.setBackground(mezclarColor(boton.getBackground(), Color.BLACK, 0.10f));
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (boton.isEnabled() && colorNormal != null) {
                    boton.setBackground(boton.getBounds().contains(e.getPoint())
                            ? mezclarColor(colorNormal, Color.WHITE, 0.12f)
                            : colorNormal);
                }
            }
        });
    }

    private static Color mezclarColor(Color base, Color mezcla, float proporcion) {
        int rojo = Math.round(base.getRed() + (mezcla.getRed() - base.getRed()) * proporcion);
        int verde = Math.round(base.getGreen() + (mezcla.getGreen() - base.getGreen()) * proporcion);
        int azul = Math.round(base.getBlue() + (mezcla.getBlue() - base.getBlue()) * proporcion);
        return new Color(rojo, verde, azul);
    }

    public static void mostrarError(String titulo, String mensaje) {
        Runnable crear = () -> {
            JDialog dialogo = crearVentanaFormulario(titulo, "Revisa la operación e inténtalo de nuevo");

            JPanel cuerpo = new JPanel(new BorderLayout());
            cuerpo.setBackground(Color.WHITE);
            cuerpo.setBorder(BorderFactory.createEmptyBorder(24, 32, 24, 32));

            JLabel icono = new JLabel("!");
            icono.setOpaque(true);
            icono.setHorizontalAlignment(JLabel.CENTER);
            icono.setPreferredSize(new Dimension(44, 44));
            icono.setFont(new Font("SansSerif", Font.BOLD, 22));
            icono.setForeground(Color.WHITE);
            icono.setBackground(new Color(220, 38, 38));
            icono.setBorder(BorderFactory.createEmptyBorder(6, 0, 6, 0));

            JLabel texto = new JLabel("<html><div style='width:300px'>" +
                    (mensaje == null || mensaje.isBlank() ? "Ha ocurrido un error inesperado." : mensaje) +
                    "</div></html>");
            texto.setFont(new Font("SansSerif", Font.PLAIN, 14));
            texto.setForeground(new Color(51, 65, 85));

            JPanel contenido = new JPanel(new BorderLayout(14, 0));
            contenido.setBackground(Color.WHITE);
            contenido.add(icono, BorderLayout.WEST);
            contenido.add(texto, BorderLayout.CENTER);
            cuerpo.add(contenido, BorderLayout.CENTER);

            JButton aceptar = crearBotonPrimario("Aceptar");
            aceptar.addActionListener(evento -> dialogo.dispose());

            JButton cerrar = crearBotonSecundario("Cerrar");
            cerrar.addActionListener(evento -> dialogo.dispose());

            dialogo.add(cuerpo, BorderLayout.CENTER);
            dialogo.add(crearPieFormulario(aceptar, cerrar), BorderLayout.SOUTH);
            dialogo.getRootPane().setDefaultButton(aceptar);
            dialogo.setVisible(true);
        };

        if (SwingUtilities.isEventDispatchThread()) {
            crear.run();
        } else {
            SwingUtilities.invokeLater(crear);
        }
    }
}
