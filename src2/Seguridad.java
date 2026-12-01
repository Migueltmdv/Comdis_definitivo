import java.io.ObjectInputFilter;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.rmi.Remote;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/** Utilidades de seguridad compartidas por cliente y servidor. */
public final class Seguridad {
    private Seguridad() { }

    public static final int MIN_CLAVE = 4;
    public static final int MAX_CLAVE = 64;
    private static final Pattern NOMBRE_VALIDO = Pattern.compile("[a-z0-9_]{3,20}");
    private static final int ITERACIONES = 20_000;
    private static final SecureRandom ALEATORIO = new SecureRandom();

    /** Sal inventada: se usa para gastar el mismo tiempo cuando el usuario no existe. */
    public static final String SAL_FALSA = nuevaSal();

    /**
     * Solo se deserializan los tipos que realmente usa la aplicación: así un
     * atacante no puede enviar objetos maliciosos por RMI (deserialización
     * insegura), ni objetos enormes para agotar la memoria del servidor.
     */
    private static final String PATRON_FILTRO =
            "maxdepth=20;maxrefs=2000;maxbytes=200000;maxarray=10000;"
          + "java.lang.*;java.util.*;java.rmi.**;sun.rmi.**;"
          + "java.lang.reflect.Proxy;EstadoInicial;ErrorServicio;InterfazServidor;InterfazCliente;!*";

    /** Filtro de deserialización + tiempos máximos de espera de RMI. */
    public static void configurarRMI(int timeoutMs) {
        System.setProperty("sun.rmi.transport.tcp.responseTimeout", String.valueOf(timeoutMs));
        System.setProperty("sun.rmi.transport.tcp.handshakeTimeout", String.valueOf(timeoutMs));
        ObjectInputFilter base = ObjectInputFilter.Config.createFilter(PATRON_FILTRO);
        ObjectInputFilter filtro = info -> {
            Class<?> c = info.serialClass();
            if (c != null && Proxy.isProxyClass(c)) {
                // Los stubs RMI son proxies dinámicos (su nombre de clase varía según la
                // versión de Java): solo se admiten si implementan NUESTRAS interfaces remotas.
                for (Class<?> i : c.getInterfaces()) {
                    if (i != InterfazCliente.class && i != InterfazServidor.class
                            && i != Remote.class) {
                        return ObjectInputFilter.Status.REJECTED;
                    }
                }
                return ObjectInputFilter.Status.ALLOWED;
            }
            return base.checkInput(info);
        };
        try {
            ObjectInputFilter.Config.setSerialFilter(filtro);
        } catch (IllegalStateException yaDefinido) {
            // el filtro global ya estaba fijado (p. ej. por -Djdk.serialFilter)
        }
    }

    /** Devuelve el nombre en minúsculas o lanza error si no es válido. */
    public static String normalizarNombre(String nombre) throws ErrorServicio {
        if (nombre != null && nombre.length() <= 100) {
            String n = nombre.trim().toLowerCase(Locale.ROOT);
            if (NOMBRE_VALIDO.matcher(n).matches()) {
                return n;
            }
        }
        throw new ErrorServicio("El nombre de usuario debe tener de 3 a 20 caracteres "
                + "(letras, números o '_')");
    }

    public static void validarClave(String clave) throws ErrorServicio {
        if (clave == null || clave.length() < MIN_CLAVE || clave.length() > MAX_CLAVE) {
            throw new ErrorServicio("La clave debe tener entre " + MIN_CLAVE + " y "
                    + MAX_CLAVE + " caracteres");
        }
    }

    public static String nuevaSal() {
        byte[] b = new byte[16];
        ALEATORIO.nextBytes(b);
        return Base64.getEncoder().encodeToString(b);
    }

    public static String nuevoToken() {
        byte[] b = new byte[24];
        ALEATORIO.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    /** PBKDF2-HMAC-SHA256 con sal: la clave nunca se guarda en claro. */
    public static String hash(String clave, String sal) {
        PBEKeySpec spec = new PBEKeySpec(clave.toCharArray(), Base64.getDecoder().decode(sal),
                ITERACIONES, 256);
        try {
            byte[] h = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(h);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        } finally {
            spec.clearPassword();
        }
    }

    /** Comparación en tiempo constante. */
    public static boolean iguales(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8),
                                     b.getBytes(StandardCharsets.UTF_8));
    }
}
