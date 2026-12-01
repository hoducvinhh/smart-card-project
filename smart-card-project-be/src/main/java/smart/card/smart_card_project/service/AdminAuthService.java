package smart.card.smart_card_project.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import smart.card.smart_card_project.config.AppProperties;
import smart.card.smart_card_project.dto.AdminLoginRequest;
import smart.card.smart_card_project.dto.AdminLoginResponse;
import smart.card.smart_card_project.entity.Admin;
import smart.card.smart_card_project.entity.AuditActorType;
import smart.card.smart_card_project.entity.AuditResultStatus;
import smart.card.smart_card_project.exception.ApiException;
import smart.card.smart_card_project.repository.AdminRepository;
import smart.card.smart_card_project.security.JwtService;

@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties appProperties;
    private final AuditLogService auditLogService;

    public AdminLoginResponse login(AdminLoginRequest request, String clientIp) {
        String username = request.username().trim();
        Admin admin = adminRepository.findByUsername(username).orElse(null);

        if (admin == null || !admin.isActive() || !passwordEncoder.matches(request.password(), admin.getPasswordHash())) {
            auditLogService.record(
                    null,
                    null,
                    AuditActorType.ADMIN_WEB,
                    username,
                    "ADMIN_LOGIN",
                    AuditResultStatus.FAILED,
                    "Invalid username or password",
                    clientIp
            );
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid username or password");
        }

        String token = jwtService.generateAdminToken(admin.getUsername(), admin.getRole(), admin.getFullName());
        auditLogService.record(
                null,
                null,
                AuditActorType.ADMIN_WEB,
                admin.getUsername(),
                "ADMIN_LOGIN",
                AuditResultStatus.SUCCESS,
                "Admin logged in successfully",
                clientIp
        );

        return new AdminLoginResponse(
                token,
                "Bearer",
                appProperties.getJwt().getExpirationMs(),
                admin.getUsername(),
                admin.getFullName(),
                admin.getRole()
        );
    }
}
