package pe.betaagroindustrial.avance.usuario;

import pe.betaagroindustrial.avance.sede.Sede;
import pe.betaagroindustrial.avance.sede.SedeResolver;
import pe.betaagroindustrial.avance.security.AccesoActual;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.usuario.dto.SupervisorRequest;
import pe.betaagroindustrial.avance.usuario.dto.UsuarioResumenResponse;

import java.util.List;
import java.util.UUID;

/**
 * Administracion de supervisores (usuarios con rol SUPERVISOR).
 *
 * La tabla usuario exige email unico y password_hash, pero un supervisor
 * de linea normalmente no inicia sesion: solo se le asigna a maquinas y
 * cortes. Por eso, si no se indican email y contrasena, se guardan un
 * email interno unico y una contrasena aleatoria que nadie conoce - esa
 * cuenta no puede iniciar sesion, y no hace falta cambiar el esquema.
 *
 * Solo se administran usuarios con rol SUPERVISOR desde aqui; ADMIN y
 * OPERADOR no se pueden editar ni desactivar por esta via.
 */
@Service
@RequiredArgsConstructor
public class UsuarioService {

    private static final String DOMINIO_SIN_ACCESO = "@sin-acceso.local";

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final SedeResolver sedeResolver;

    @Transactional(readOnly = true)
    public List<UsuarioResumenResponse> listarPorRol(Rol rol, boolean incluirInactivos) {
        List<Usuario> usuarios = incluirInactivos
                ? usuarioRepository.findByRolOrderByNombreCompletoAsc(rol)
                : usuarioRepository.findByRolAndActivoTrueOrderByNombreCompletoAsc(rol);
        // Cada quien ve a los de sus sedes (y a los que trabajan en todas).
        return usuarios.stream()
                .filter(u -> AccesoActual.todasLasSedes() || u.accedeATodasLasSedes()
                        || (u.getSede() != null && AccesoActual.puedeSede(u.getSede().getId())))
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public UsuarioResumenResponse crearSupervisor(SupervisorRequest request) {
        boolean traeEmail = request.email() != null && !request.email().isBlank();
        boolean traePassword = request.password() != null && !request.password().isBlank();

        if (traeEmail != traePassword) {
            throw new BusinessRuleException(
                    "Para que el supervisor pueda iniciar sesión indica email y contraseña; "
                            + "si no va a iniciar sesión, deja ambos vacíos.");
        }

        String email = traeEmail
                ? request.email().trim().toLowerCase()
                : "supervisor-" + UUID.randomUUID() + DOMINIO_SIN_ACCESO;
        String password = traePassword ? request.password() : UUID.randomUUID().toString();

        if (usuarioRepository.existsByEmail(email)) {
            throw new BusinessRuleException("Ya existe un usuario con ese email.");
        }

        Sede sede = sedeResolver.resolver(request.sedeId());

        Usuario supervisor = Usuario.builder()
                .nombreCompleto(request.nombreCompleto().trim())
                .email(email)
                .passwordHash(passwordEncoder.encode(password))
                .rol(Rol.SUPERVISOR)
                .activo(true)
                .sede(sede)
                .permisos(new java.util.HashSet<>(PlantillasPermisos.de(Rol.SUPERVISOR)))
                .build();

        return toResponse(usuarioRepository.save(supervisor));
    }

    @Transactional
    public UsuarioResumenResponse actualizarSupervisor(Long id, SupervisorRequest request) {
        Usuario supervisor = buscarSupervisor(id);
        supervisor.setNombreCompleto(request.nombreCompleto().trim());
        return toResponse(usuarioRepository.save(supervisor));
    }

    /** Asigna (o cambia) la sede de un supervisor. Quien lo pide debe tener acceso a ambas. */
    @Transactional
    public UsuarioResumenResponse asignarSede(Long id, Long sedeId) {
        Usuario supervisor = buscarSupervisor(id);
        supervisor.setSede(sedeResolver.resolver(sedeId));
        supervisor.setTodasLasSedes(false);
        return toResponse(usuarioRepository.save(supervisor));
    }

    @Transactional
    public void desactivar(Long id) {
        Usuario supervisor = buscarSupervisor(id);
        supervisor.setActivo(false);
        usuarioRepository.save(supervisor);
    }

    @Transactional
    public UsuarioResumenResponse reactivar(Long id) {
        Usuario supervisor = buscarSupervisor(id);
        supervisor.setActivo(true);
        return toResponse(usuarioRepository.save(supervisor));
    }

    private Usuario buscarSupervisor(Long id) {
        Usuario usuario = usuarioRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Supervisor", id));
        if (usuario.getRol() != Rol.SUPERVISOR) {
            throw new BusinessRuleException("Solo se pueden administrar usuarios con rol SUPERVISOR.");
        }
        // Uno sin sede o de todas las sedes solo lo administra quien tambien ve todas.
        if (usuario.accedeATodasLasSedes() || usuario.getSede() == null) {
            if (!AccesoActual.todasLasSedes()) {
                throw new org.springframework.security.access.AccessDeniedException(
                        "No tienes acceso a los datos de esa sede.");
            }
        } else {
            AccesoActual.exigirSede(usuario.getSede().getId());
        }
        return usuario;
    }

    private UsuarioResumenResponse toResponse(Usuario u) {
        return new UsuarioResumenResponse(u.getId(), u.getNombreCompleto(), u.getRol().name(), u.isActivo(),
                u.getSede() != null ? u.getSede().getId() : null,
                u.getSede() != null ? u.getSede().getNombre() : null,
                u.accedeATodasLasSedes());
    }
}
