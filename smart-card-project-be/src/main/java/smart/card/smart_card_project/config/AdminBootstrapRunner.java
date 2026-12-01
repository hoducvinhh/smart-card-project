package smart.card.smart_card_project.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import smart.card.smart_card_project.entity.Admin;
import smart.card.smart_card_project.repository.AdminRepository;

@Slf4j
@Component
@RequiredArgsConstructor
public class AdminBootstrapRunner implements ApplicationRunner {

    private final AdminRepository adminRepository;
    private final PasswordEncoder passwordEncoder;
    private final AppProperties appProperties;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (adminRepository.count() > 0) {
            return;
        }
        String username = appProperties.getBootstrap().getAdminUsername().trim();
        String rawPassword = appProperties.getBootstrap().getAdminPassword();
        String fullName = appProperties.getBootstrap().getAdminFullName().trim();

        Admin admin = Admin.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(rawPassword))
                .fullName(fullName)
                .role("ADMIN")
                .active(true)
                .build();
        adminRepository.save(admin);
        log.info("Bootstrapped initial admin user '{}' from environment configuration", username);
    }
}
