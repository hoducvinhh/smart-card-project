package smart.card.smart_card_project.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import smart.card.smart_card_project.entity.Admin;

import java.util.Optional;
import java.util.UUID;

public interface AdminRepository extends JpaRepository<Admin, UUID> {
    Optional<Admin> findByUsername(String username);
}
