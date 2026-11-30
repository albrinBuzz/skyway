package com.SkyWay.mobile.controller;

import com.SkyWay.mobile.dto.MobileDtos.*;
import com.SkyWay.mobile.service.MobileAuthService;
import com.SkyWay.mobile.service.MobileException;
import com.SkyWay.mobile.service.MobileReadService;
import com.SkyWay.modules.usuario.domain.service.RecuperacionContrasenaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/mobile/auth")
public class MobileAuthController {
    private final MobileAuthService auth;
    private final MobileReadService readService;
    private final RecuperacionContrasenaService recuperacionService;
    public MobileAuthController(MobileAuthService auth, MobileReadService readService,
            RecuperacionContrasenaService recuperacionService) {
        this.auth = auth;
        this.readService = readService;
        this.recuperacionService = recuperacionService;
    }

    @PostMapping("/login") public LoginResponse login(@Valid @RequestBody LoginRequest body) { return auth.login(body); }

    @PostMapping("/consulta-pnr")
    public ResponseEntity<ConsultaPnrResponse> consultarPnr(@Valid @RequestBody PnrLookupRequest body) {
        return ResponseEntity.ok(readService.consultarPorPnr(body.codigoPnr(), body.apellido()));
    }

    @PostMapping("/registro")
    public ResponseEntity<LoginResponse> registro(@Valid @RequestBody RegistroRequest body) {
        return ResponseEntity.ok(auth.registrar(body));
    }

    @PostMapping("/recuperar-contrasena")
    public ResponseEntity<RecuperacionResponse> recuperarContrasena(
            @Valid @RequestBody RecuperarContrasenaRequest body,
            HttpServletRequest request) {
        String correo = body != null && body.correoElectronico() != null ? body.correoElectronico().trim() : "";
        int arroba = correo.indexOf('@');
        if (correo.isEmpty() || correo.length() > 100 || arroba <= 0 || arroba == correo.length() - 1) {
            throw new MobileException(HttpStatus.BAD_REQUEST, "DATOS_INVALIDOS", "Revisa los datos enviados.");
        }
        var r = recuperacionService.solicitarRecuperacion(
                correo,
                ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString(),
                request);
        if (r.exitoso()) {
            return ResponseEntity.ok(new RecuperacionResponse(r.mensaje(), r.segundosEsperaReenvio()));
        }
        if (r.segundosEsperaReenvio() > 0) {
            throw new MobileException(HttpStatus.TOO_MANY_REQUESTS, "ESPERA_REENVIO", r.mensaje());
        }
        throw new MobileException(HttpStatus.BAD_REQUEST, "RECUPERACION_INVALIDA", r.mensaje());
    }

    @PostMapping("/restablecer-contrasena")
    public ResponseEntity<RecuperacionResponse> restablecerContrasena(
            @Valid @RequestBody RestablecerContrasenaRequest body,
            HttpServletRequest request) {
        String token = body != null && body.token() != null ? body.token().trim() : "";
        String nueva = body != null ? body.nuevaContrasena() : null;
        String confirmar = body != null ? body.confirmarContrasena() : null;
        if (token.isEmpty() || token.length() > 128
                || nueva == null || nueva.isBlank() || nueva.length() < 8 || nueva.length() > 72
                || confirmar == null || confirmar.isBlank() || confirmar.length() < 8 || confirmar.length() > 72) {
            throw new MobileException(HttpStatus.BAD_REQUEST, "DATOS_INVALIDOS", "Revisa los datos enviados.");
        }
        var r = recuperacionService.restablecerContrasena(
                token,
                nueva,
                confirmar,
                request);
        if (r.exitoso()) {
            return ResponseEntity.ok(new RecuperacionResponse(r.mensaje(), 0L));
        }
        throw new MobileException(HttpStatus.BAD_REQUEST, "RECUPERACION_INVALIDA", r.mensaje());
    }

    @GetMapping("/me") public Perfil me(@AuthenticationPrincipal Jwt jwt) { return auth.perfil(jwt.getSubject()); }

    @PatchMapping("/perfil/correo")
    public Perfil actualizarCorreo(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ActualizarCorreoRequest body) {
        return auth.actualizarCorreo(jwt.getSubject(), body);
    }

    @PatchMapping("/perfil/contrasena")
    public ResponseEntity<Void> cambiarContrasena(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CambiarContrasenaRequest body) {
        auth.cambiarContrasena(jwt.getSubject(), body);
        return ResponseEntity.noContent().build();
    }
}
