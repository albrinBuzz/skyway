package com.SkyWay.mobile.controller;

import com.SkyWay.modules.usuario.domain.service.RecuperacionContrasenaService;
import com.SkyWay.modules.usuario.domain.service.RecuperacionContrasenaService.ResultadoOperacion;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MobileAuthControllerTest {

    private static final String MENSAJE_NEUTRO =
            "Si el correo ingresado está asociado a una cuenta de SkyWay, enviamos un enlace y token de seguridad válido por 15 minutos.";

    private StubRecuperacionService recuperacionService;
    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    private static final class StubRecuperacionService implements RecuperacionContrasenaService {
        ResultadoOperacion respuestaSolicitar = ResultadoOperacion.ok(MENSAJE_NEUTRO, 60L);
        ResultadoOperacion respuestaRestablecer = ResultadoOperacion.ok("OK");
        int llamadas = 0;
        String ultimoCorreo;
        String ultimoToken;
        String ultimaNueva;
        String ultimaConfirmar;

        @Override
        public ResultadoOperacion solicitarRecuperacion(String correo, String urlBaseApp, HttpServletRequest request) {
            llamadas++;
            ultimoCorreo = correo;
            return respuestaSolicitar;
        }

        @Override
        public ResultadoOperacion validarToken(String token) {
            llamadas++;
            return ResultadoOperacion.ok("OK");
        }

        @Override
        public ResultadoOperacion restablecerContrasena(String token, String nuevaContrasena, String confirmarContrasena, HttpServletRequest request) {
            llamadas++;
            ultimoToken = token;
            ultimaNueva = nuevaContrasena;
            ultimaConfirmar = confirmarContrasena;
            return respuestaRestablecer;
        }
    }

    @BeforeEach
    void setUp() {
        recuperacionService = new StubRecuperacionService();

        MobileAuthController controller = new MobileAuthController(null, null, recuperacionService);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-11-30T00:00:00Z"), ZoneOffset.UTC);

        objectMapper = new ObjectMapper().registerModule(new JavaTimeModule());

        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new MobileExceptionHandler(fixedClock))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(objectMapper))
                .build();
    }

    @Test
    @DisplayName("recuperar-contrasena retorna 200 con mensaje neutro y cooldown cuando el servicio responde ok")
    void recuperarContrasenaOk() throws Exception {
        recuperacionService.respuestaSolicitar = ResultadoOperacion.ok(MENSAJE_NEUTRO, 60L);

        mockMvc.perform(post("/api/v1/mobile/auth/recuperar-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("correoElectronico", "pasajero@test.cl"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mensaje").value(MENSAJE_NEUTRO))
                .andExpect(jsonPath("$.segundosEsperaReenvio").value(60));
        assertEquals("pasajero@test.cl", recuperacionService.ultimoCorreo);
    }

    @Test
    @DisplayName("recuperar-contrasena retorna 429 ESPERA_REENVIO cuando el cooldown está activo")
    void recuperarContrasenaEsperaReenvio() throws Exception {
        recuperacionService.respuestaSolicitar =
                ResultadoOperacion.espera("Debes esperar 42 segundos antes de solicitar un nuevo token.", 42L);

        mockMvc.perform(post("/api/v1/mobile/auth/recuperar-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("correoElectronico", "pasajero@test.cl"))))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.codigo").value("ESPERA_REENVIO"))
                .andExpect(jsonPath("$.mensaje").value("Debes esperar 42 segundos antes de solicitar un nuevo token."))
                .andExpect(jsonPath("$.fecha").exists());
    }

    @Test
    @DisplayName("recuperar-contrasena retorna 400 RECUPERACION_INVALIDA cuando el servicio responde error")
    void recuperarContrasenaError() throws Exception {
        recuperacionService.respuestaSolicitar = ResultadoOperacion.error("Ingresa un correo electrónico válido.");

        mockMvc.perform(post("/api/v1/mobile/auth/recuperar-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("correoElectronico", "invalido@localhost"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("RECUPERACION_INVALIDA"))
                .andExpect(jsonPath("$.mensaje").value("Ingresa un correo electrónico válido."))
                .andExpect(jsonPath("$.fecha").exists());
    }

    @Test
    @DisplayName("recuperar-contrasena rechaza payloads inválidos vía @Valid con 400 DATOS_INVALIDOS")
    void recuperarContrasenaValidacionDto() throws Exception {
        mockMvc.perform(post("/api/v1/mobile/auth/recuperar-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"correoElectronico\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));

        mockMvc.perform(post("/api/v1/mobile/auth/recuperar-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"correoElectronico\":\"no-es-correo\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));

        String correoLargo = "a".repeat(95) + "@test.cl";
        mockMvc.perform(post("/api/v1/mobile/auth/recuperar-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("correoElectronico", correoLargo))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));

        assertEquals(0, recuperacionService.llamadas);
    }

    @Test
    @DisplayName("restablecer-contrasena retorna 200 cuando el token y contraseña son válidos")
    void restablecerContrasenaOk() throws Exception {
        String tokenValido = "x".repeat(43);
        recuperacionService.respuestaRestablecer =
                ResultadoOperacion.ok("Tu contraseña ha sido actualizada correctamente. Ya puedes iniciar sesión.");

        mockMvc.perform(post("/api/v1/mobile/auth/restablecer-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", tokenValido,
                                "nuevaContrasena", "ClaveSegura1",
                                "confirmarContrasena", "ClaveSegura1"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mensaje").value("Tu contraseña ha sido actualizada correctamente. Ya puedes iniciar sesión."))
                .andExpect(jsonPath("$.segundosEsperaReenvio").value(0));
        assertEquals(tokenValido, recuperacionService.ultimoToken);
        assertEquals("ClaveSegura1", recuperacionService.ultimaNueva);
        assertEquals("ClaveSegura1", recuperacionService.ultimaConfirmar);
    }

    @Test
    @DisplayName("restablecer-contrasena retorna 400 RECUPERACION_INVALIDA cuando el servicio rechaza la operación")
    void restablecerContrasenaError() throws Exception {
        String tokenInexistente = "x".repeat(43);
        recuperacionService.respuestaRestablecer =
                ResultadoOperacion.error("El token de recuperación no existe o es inválido.");

        mockMvc.perform(post("/api/v1/mobile/auth/restablecer-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", tokenInexistente,
                                "nuevaContrasena", "ClaveSegura1",
                                "confirmarContrasena", "ClaveSegura1"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("RECUPERACION_INVALIDA"))
                .andExpect(jsonPath("$.mensaje").value("El token de recuperación no existe o es inválido."))
                .andExpect(jsonPath("$.fecha").exists());
    }

    @Test
    @DisplayName("restablecer-contrasena rechaza payloads inválidos vía @Valid con 400 DATOS_INVALIDOS")
    void restablecerContrasenaValidacionDto() throws Exception {
        mockMvc.perform(post("/api/v1/mobile/auth/restablecer-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", "",
                                "nuevaContrasena", "ClaveSegura1",
                                "confirmarContrasena", "ClaveSegura1"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));

        mockMvc.perform(post("/api/v1/mobile/auth/restablecer-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", "x".repeat(43),
                                "nuevaContrasena", "abc1234",
                                "confirmarContrasena", "abc1234"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));

        mockMvc.perform(post("/api/v1/mobile/auth/restablecer-contrasena")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "token", "x".repeat(129),
                                "nuevaContrasena", "ClaveSegura1",
                                "confirmarContrasena", "ClaveSegura1"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("DATOS_INVALIDOS"));

        assertEquals(0, recuperacionService.llamadas);
    }
}
