package dev.devassess.challenge.infra.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface StackProfileRepository extends JpaRepository<StackProfileEntity, String> {
}
