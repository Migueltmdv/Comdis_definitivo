import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;

/** Ventana principal: lista de amigos (● en línea / ○ sin conexión) y pestañas de chat. */
public class VentanaChat extends JFrame implements ImplementacionCliente.Oyente {
    private final ImplementacionCliente cliente;
    private final DefaultListModel<String> modelo = new DefaultListModel<>();
    private final JList<String> lista = new JList<>(modelo);
    private final JTabbedPane pestanas = new JTabbedPane();
    private final Map<String, PanelChat> chats = new HashMap<>();
    private final JLabel estado = new JLabel(" ");

    public VentanaChat(ImplementacionCliente cliente, List<String> pendientes) {
        super("Mensajería RMI - " + cliente.usuario());
        this.cliente = cliente;
        cliente.setOyente(this);

        lista.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object v, int i,
                                                          boolean sel, boolean foco) {
                JLabel e = (JLabel) super.getListCellRendererComponent(l, v, i, sel, foco);
                boolean on = VentanaChat.this.cliente.estaConectado((String) v);
                e.setText((on ? "● " : "○ ") + v);
                if (!sel) {
                    e.setForeground(on ? new Color(0, 130, 0) : Color.GRAY);
                }
                return e;
            }
        });
        lista.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                String a = lista.getSelectedValue();
                if (e.getClickCount() == 2 && a != null) {
                    abrirChat(a, true);
                }
            }
        });

        JButton anadir = new JButton("Añadir amigo…");
        anadir.addActionListener(e -> anadirAmigo());
        JButton clave = new JButton("Cambiar clave…");
        clave.addActionListener(e -> cambiarClave());
        JPanel botones = new JPanel(new GridLayout(2, 1, 4, 4));
        botones.add(anadir);
        botones.add(clave);

        JPanel izquierda = new JPanel(new BorderLayout(4, 4));
        izquierda.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 3));
        izquierda.add(new JLabel("Amigos (doble clic para chatear)"), BorderLayout.NORTH);
        izquierda.add(new JScrollPane(lista), BorderLayout.CENTER);
        izquierda.add(botones, BorderLayout.SOUTH);
        izquierda.setPreferredSize(new Dimension(220, 0));

        pestanas.addChangeListener(e -> {
            int i = pestanas.getSelectedIndex();
            if (i >= 0) {
                pestanas.setTitleAt(i, pestanas.getTitleAt(i).replace(" *", ""));
            }
        });
        estado.setBorder(BorderFactory.createEmptyBorder(2, 8, 4, 8));

        add(izquierda, BorderLayout.WEST);
        add(pestanas, BorderLayout.CENTER);
        add(estado, BorderLayout.SOUTH);
        setSize(760, 480);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cerrar();
            }
        });
        Runtime.getRuntime().addShutdownHook(new Thread(cliente::desconectar)); // Ctrl+C

        refrescar();
        SwingUtilities.invokeLater(() -> pendientes.forEach(this::preguntarSolicitud));
    }

    // ------------------------------------------------------------------ acciones

    private void cerrar() {
        new Thread(() -> {
            cliente.desconectar();
            System.exit(0);
        }).start();
    }

    private void anadirAmigo() {
        String n = JOptionPane.showInputDialog(this, "Nombre de usuario de tu amigo:",
                "Añadir amigo", JOptionPane.QUESTION_MESSAGE);
        if (n != null && !n.isBlank()) {
            segundoPlano("Solicitud enviada a '" + n.trim() + "'",
                    () -> cliente.solicitarAmistad(n.trim()));
        }
    }

    private void cambiarClave() {
        JPasswordField nueva = new JPasswordField();
        JPasswordField repetir = new JPasswordField();
        Object[] campos = {"Nueva clave:", nueva, "Repite la nueva clave:", repetir};
        if (JOptionPane.showConfirmDialog(this, campos, "Cambiar clave",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        String a = new String(nueva.getPassword());
        if (!a.equals(new String(repetir.getPassword()))) {
            aviso("Las claves no coinciden");
            return;
        }
        segundoPlano("Clave modificada correctamente", () -> cliente.cambiarClave(a));
    }

    private void preguntarSolicitud(String de) {
        int r = JOptionPane.showConfirmDialog(this,
                "'" + de + "' quiere ser tu amigo. ¿Aceptar la solicitud?\n"
                + "(Cancelar la deja pendiente para más tarde)",
                "Solicitud de amistad", JOptionPane.YES_NO_CANCEL_OPTION);
        if (r == JOptionPane.YES_OPTION) {
            segundoPlano(null, () -> cliente.responderSolicitud(de, true));
        } else if (r == JOptionPane.NO_OPTION) {
            segundoPlano("Solicitud de '" + de + "' rechazada",
                    () -> cliente.responderSolicitud(de, false));
        }
    }

    /** Ejecuta una llamada remota fuera del hilo de la interfaz y muestra el resultado. */
    private void segundoPlano(String exito, ImplementacionCliente.Accion accion) {
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                accion.ejecutar();
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    if (exito != null) {
                        estado.setText(exito);
                    }
                } catch (Exception e) {
                    estado.setText(Cliente.textoError(e));
                }
            }
        }.execute();
    }

    // -------------------------------------------------------------------- chats

    private PanelChat abrirChat(String amigo, boolean seleccionar) {
        PanelChat p = chats.get(amigo);
        if (p == null) {
            p = new PanelChat(amigo);
            chats.put(amigo, p);
            pestanas.addTab(amigo, p);
        }
        if (seleccionar) {
            pestanas.setSelectedComponent(p);
            p.campo.requestFocusInWindow();
        }
        return p;
    }

    private void refrescar() {
        String sel = lista.getSelectedValue();
        modelo.clear();
        for (String a : cliente.amigosOrdenados()) {
            modelo.addElement(a);
        }
        if (sel != null) {
            lista.setSelectedValue(sel, true);
        }
        chats.forEach((n, p) -> p.activar(cliente.estaConectado(n)));
        lista.repaint();
    }

    private class PanelChat extends JPanel {
        final String amigo;
        final JTextArea area = new JTextArea();
        final JTextField campo = new JTextField();
        final JButton enviar = new JButton("Enviar");

        PanelChat(String amigo) {
            super(new BorderLayout(4, 4));
            this.amigo = amigo;
            area.setEditable(false);
            area.setLineWrap(true);
            area.setWrapStyleWord(true);
            JPanel abajo = new JPanel(new BorderLayout(4, 4));
            abajo.add(campo, BorderLayout.CENTER);
            abajo.add(enviar, BorderLayout.EAST);
            setBorder(BorderFactory.createEmptyBorder(6, 3, 3, 6));
            add(new JScrollPane(area), BorderLayout.CENTER);
            add(abajo, BorderLayout.SOUTH);
            campo.addActionListener(e -> enviarTexto());
            enviar.addActionListener(e -> enviarTexto());
            activar(cliente.estaConectado(amigo));
        }

        void activar(boolean enLinea) {
            campo.setEnabled(enLinea);
            enviar.setEnabled(enLinea);
        }

        void enviarTexto() {
            String t = campo.getText().trim();
            if (t.isEmpty()) {
                return;
            }
            campo.setText("");
            area.append("yo: " + t + "\n");
            cliente.enviar(amigo, t);
        }
    }

    // ------------------------------------------------- eventos (hilos RMI -> EDT)

    @Override
    public void listaAmigosCambiada() {
        SwingUtilities.invokeLater(this::refrescar);
    }

    @Override
    public void mensaje(String de, String texto) {
        SwingUtilities.invokeLater(() -> {
            PanelChat p = abrirChat(de, false);
            p.area.append(de + ": " + texto + "\n");
            int i = pestanas.indexOfComponent(p);
            if (pestanas.getSelectedIndex() != i && !pestanas.getTitleAt(i).endsWith(" *")) {
                pestanas.setTitleAt(i, de + " *");
            }
        });
    }

    @Override
    public void solicitud(String de) {
        SwingUtilities.invokeLater(() -> preguntarSolicitud(de));
    }

    @Override
    public void aviso(String texto) {
        SwingUtilities.invokeLater(() -> estado.setText(texto));
    }
}
