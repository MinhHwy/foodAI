package com.foodai.backend.auth;

import java.io.IOException;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import tools.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(JwtProperties.class)
public class SecurityConfig {

	private final ObjectMapper objectMapper;
	private final org.springframework.beans.factory.ObjectProvider<com.foodai.backend.security.HealthAccessAuditAdapter> accessAudits;

	public SecurityConfig(ObjectMapper objectMapper) {
		this(objectMapper, null);
	}

	@org.springframework.beans.factory.annotation.Autowired
	public SecurityConfig(ObjectMapper objectMapper,
			org.springframework.beans.factory.ObjectProvider<com.foodai.backend.security.HealthAccessAuditAdapter> accessAudits) {
		this.objectMapper = objectMapper;
		this.accessAudits = accessAudits;
	}

	@Bean
	PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

	@Bean
	SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter)
			throws Exception {
		http
				.cors(Customizer.withDefaults())
				.csrf(AbstractHttpConfigurer::disable)
				.sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
				.authorizeHttpRequests(auth -> auth
						.requestMatchers("/api/v1/auth/**").permitAll()
						.requestMatchers("/api/v1/internal/recognitions/**").permitAll()
						.requestMatchers("/api/health", "/api/v1/images/health").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/v1/images/local/*").permitAll()
						.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
						.requestMatchers(HttpMethod.GET, "/api/v1/audit-logs", "/api/v1/audit-logs/**").hasRole("ADMIN")
						.requestMatchers("/api/v1/audit-logs", "/api/v1/audit-logs/**").denyAll()
						.requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
						.anyRequest().authenticated())
				.exceptionHandling(handling -> handling.authenticationEntryPoint(unauthorizedEntryPoint())
						.accessDeniedHandler((request, response, failure) -> {
							boolean adminPath = request.getRequestURI().substring(request.getContextPath().length()).startsWith("/api/v1/admin/");
							response.setStatus(403);
							response.setContentType("application/json");
							response.setCharacterEncoding("UTF-8");
							response.setHeader("Cache-Control", "no-store");
							objectMapper.writeValue(response.getWriter(), adminPath
									? com.foodai.backend.admin.AdminResponse.error("ADMIN_REQUIRED", "Admin access required.")
									: com.foodai.backend.admin.AdminResponse.error("FORBIDDEN", "Access denied."));
						}))
				.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);
		return http.build();
	}

	private AuthenticationEntryPoint unauthorizedEntryPoint() {
		return (HttpServletRequest request, HttpServletResponse response, org.springframework.security.core.AuthenticationException ex) -> {
			if (response.isCommitted()) {
				return;
			}
			if (com.foodai.backend.security.HealthDataAccessConfiguration.protects(request) && accessAudits != null) {
				try {
					accessAudits.getObject().record(request, null,
							com.foodai.backend.service.AuditLogService.HealthAction.UNKNOWN_ROUTE, null, false);
				} catch (RuntimeException auditUnavailable) {
					// Remain denied even when the denied-access log cannot be stored; never expose data.
					org.slf4j.LoggerFactory.getLogger(SecurityConfig.class).warn("Denied health request audit unavailable");
				}
			}
			response.setHeader("Cache-Control", "no-store");
			response.setStatus(HttpStatus.UNAUTHORIZED.value());
			response.setContentType("application/json");
			response.setCharacterEncoding("UTF-8");
			AuthenticationProblem body = new AuthenticationProblem(
					"about:blank", "Unauthorized", 401,
					"Yêu cầu cần xác thực. Hãy đăng nhập và gửi kèm header 'Authorization: Bearer <token>'.",
					Instant.now().toString());
			try {
				response.getWriter().write(objectMapper.writeValueAsString(body));
			}
			catch (IOException writerFailure) {
				// response channel already broken; nothing more to do
			}
		};
	}

	@Bean
	CorsConfigurationSource corsConfigurationSource(
			@Value("${foodai.cors.allowed-origin-patterns:http://localhost:3000,http://127.0.0.1:5500}") String allowedOrigins) {
		CorsConfiguration configuration = new CorsConfiguration();
		List<String> origins = Arrays.stream(allowedOrigins.split(","))
				.map(String::trim)
				.filter(origin -> !origin.isEmpty())
				.toList();
		configuration.setAllowedOrigins(origins);
		configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE", "OPTIONS"));
		configuration.setAllowedHeaders(List.of("*"));
		configuration.setExposedHeaders(List.of("ETag"));
		UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
		source.registerCorsConfiguration("/api/**", configuration);
		return source;
	}

	private record AuthenticationProblem(String type, String title, int status, String detail, String timestamp) {
	}
}
