/**
 * Error "de negocio" que el servidor devuelve al cliente (clave incorrecta,
 * usuario inexistente...). Solo transporta un mensaje: nunca causas ni trazas
 * de pila, para no filtrar detalles internos del servidor.
 */
public class ErrorServicio extends Exception {
    private static final long serialVersionUID = 1L;

    public ErrorServicio(String mensaje) {
        super(mensaje);
    }

    @Override
    public synchronized Throwable fillInStackTrace() {
        return this; // sin traza de pila
    }
}
