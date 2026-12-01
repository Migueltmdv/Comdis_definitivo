import java.awt.GridLayout;
import java.awt.event.ActionListener;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingWorker;

/** Pantalla de acceso: entrar con usuario y clave, o registrarse como usuario nuevo. */
public class VentanaAcceso {
    private VentanaAcceso() { }

    static void mostrar(String host, int puerto, String id) {
        JFrame f = new JFrame("Mensajería RMI - Acceso");
        JTextField tHost = new JTextField(host);
        JTextField tPuerto = new JTextField(String.valueOf(puerto));
        JTextField tUsuario = new JTextField(id);
        JPasswordField tClave = new JPasswordField();
        JButton entrar = new JButton("Entrar");
        JButton registrar = new JButton("Registrarse");
        JLabel estado = new JLabel(" ");

        JPanel campos = new JPanel(new GridLayout(0, 2, 6, 6));
        campos.add(new JLabel("Servidor:"));
        campos.add(tHost);
        campos.add(new JLabel("Puerto:"));
        campos.add(tPuerto);
        campos.add(new JLabel("Usuario:"));
        campos.add(tUsuario);
        campos.add(new JLabel("Clave:"));
        campos.add(tClave);
        campos.add(registrar);
        campos.add(entrar);

        JPanel raiz = new JPanel(new java.awt.BorderLayout(6, 6));
        raiz.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        raiz.add(campos, java.awt.BorderLayout.CENTER);
        raiz.add(estado, java.awt.BorderLayout.SOUTH);
        f.add(raiz);
        f.getRootPane().setDefaultButton(entrar);
        f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        f.pack();
        f.setSize(360, f.getHeight());
        f.setLocationRelativeTo(null);

        ActionListener alEntrar = e -> {
            entrar.setEnabled(false);
            registrar.setEnabled(false);
            estado.setText("Conectando…");
            new SwingWorker<Object[], Void>() {
                @Override
                protected Object[] doInBackground() throws Exception {
                    ImplementacionCliente c = new ImplementacionCliente(tHost.getText().trim(),
                            Integer.parseInt(tPuerto.getText().trim()),
                            tUsuario.getText(), new String(tClave.getPassword()));
                    List<String> pendientes = c.conectar();
                    return new Object[] {c, pendientes};
                }

                @Override
                @SuppressWarnings("unchecked")
                protected void done() {
                    try {
                        Object[] r = get();
                        new VentanaChat((ImplementacionCliente) r[0], (List<String>) r[1]).setVisible(true);
                        f.dispose();
                    } catch (Exception ex) {
                        estado.setText(Cliente.textoError(ex));
                        entrar.setEnabled(true);
                        registrar.setEnabled(true);
                    }
                }
            }.execute();
        };
        entrar.addActionListener(alEntrar);

        registrar.addActionListener(e -> {
            JPasswordField repetir = new JPasswordField();
            Object[] msg = {"Repite la clave para confirmar el registro:", repetir};
            if (JOptionPane.showConfirmDialog(f, msg, "Registro",
                    JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
                return;
            }
            String clave = new String(tClave.getPassword());
            if (!clave.equals(new String(repetir.getPassword()))) {
                estado.setText("Las claves no coinciden");
                return;
            }
            entrar.setEnabled(false);
            registrar.setEnabled(false);
            new SwingWorker<Void, Void>() {
                @Override
                protected Void doInBackground() throws Exception {
                    ImplementacionCliente.registrar(tHost.getText().trim(),
                            Integer.parseInt(tPuerto.getText().trim()),
                            tUsuario.getText(), clave);
                    return null;
                }

                @Override
                protected void done() {
                    try {
                        get();
                        estado.setText("Usuario registrado. Ya puedes entrar.");
                    } catch (Exception ex) {
                        estado.setText(Cliente.textoError(ex));
                    }
                    entrar.setEnabled(true);
                    registrar.setEnabled(true);
                }
            }.execute();
        });

        f.setVisible(true);
    }
}
