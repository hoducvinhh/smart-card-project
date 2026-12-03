package smart.card.smart_card_project.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import smart.card.smart_card_project.entity.LoanChallenge;

import java.util.UUID;

public interface LoanChallengeRepository extends JpaRepository<LoanChallenge, UUID> {
}
