package pe.betaagroindustrial.avance.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import pe.betaagroindustrial.avance.sede.Sede;
import pe.betaagroindustrial.avance.usuario.Rol;
import pe.betaagroindustrial.avance.usuario.Usuario;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AccesoPorSedeTest {

    private static final long ICA = 1L;
    private static final long CHINCHA = 2L;

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    private static void entrar(Usuario u) {
        SecurityContextHolder.getContext()
                .setAuthentication(new UsernamePasswordAuthenticationToken(u, null, u.getAuthorities()));
    }

    private static Usuario operador(Long sedeId, boolean todas) {
        return Usuario.builder()
                .rol(Rol.OPERADOR)
                .sede(sedeId == null ? null : Sede.builder().id(sedeId).nombre("S" + sedeId).build())
                .todasLasSedes(todas)
                .build();
    }

    @Test
    void soloAccedeASuSede() {
        entrar(operador(CHINCHA, false));
        assertDoesNotThrow(() -> AccesoActual.exigirSede(CHINCHA));
        assertThrows(AccessDeniedException.class, () -> AccesoActual.exigirSede(ICA));
    }

    @Test
    void conTodasLasSedesOSiendoSuperAdminAccedeACualquiera() {
        entrar(operador(null, true));
        assertDoesNotThrow(() -> AccesoActual.exigirSede(ICA));
        entrar(Usuario.builder().rol(Rol.SUPER_ADMIN).build());
        assertDoesNotThrow(() -> AccesoActual.exigirSede(CHINCHA));
    }

    @Test
    void sinSedeOSinSesionNoAccede() {
        assertThrows(AccessDeniedException.class, () -> AccesoActual.exigirSede(ICA));
        entrar(operador(null, false));
        assertThrows(AccessDeniedException.class, () -> AccesoActual.exigirSede(ICA));
    }
}
