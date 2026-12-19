package dev.devassess.challenge.infra.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ChallengeRepository extends JpaRepository<ChallengeEntity, UUID> {
}
