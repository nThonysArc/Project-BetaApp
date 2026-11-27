package pe.betaagroindustrial.avance.security;

import pe.betaagroindustrial.avance.usuario.Usuario;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import pe.betaagroindustrial.avance.usuario.Permiso;

/**
 * Consulta de permisos del usuario autenticado para reglas que dependen de los DATOS de la
 * peticion (ej.: editar un corte de un proceso cerrado), donde @PreAuthorize no alcanza.
 */
public final class AccesoActual {

    private AccesoActual() {
    }

    public static boolean tiene(Permiso permiso) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals(permiso.authority()));
    }

    public static void exigir(Permiso permiso, String mensaje) {
        if (!tiene(permiso)) {
            throw new AccessDeniedException(mensaje);
        }
    }

    /** Usuario autenticado (el principal que arma el filtro JWT), o null. */
    public static Usuario usuario() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Usuario u ? u : null;
    }

    /** ¿El usuario autenticado puede ver y operar los datos de esa sede? Sin usuario, no. */
    public static boolean puedeSede(Long sedeId) {
        Usuario u = usuario();
        return u != null && u.puedeAccederSede(sedeId);
    }

    public static boolean todasLasSedes() {
        Usuario u = usuario();
        return u != null && u.accedeATodasLasSedes();
    }

    public static void exigirSede(Long sedeId) {
        if (!puedeSede(sedeId)) {
            throw new AccessDeniedException("No tienes acceso a los datos de esa sede.");
        }
    }
}
