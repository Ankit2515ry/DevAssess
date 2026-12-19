package dev.devassess.challenge.infra.persistence;

import dev.devassess.challenge.domain.StackProfileStatus;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A technology we can run, with a fixed image: java-spring-maven@2. */
@Entity
@Table(name = "stack_profiles")
class StackProfileEntity {

    @Id
    private String id;
    private String family;
    private String imageDigest;
    private int reservationMb;
    private int limitMb;
    private String visibleTestCommand;
    @Enumerated(EnumType.STRING)
    private StackProfileStatus status;

    protected StackProfileEntity() {   // JPA needs a constructor without parameters
    }

    StackProfileEntity(String id, String family, String imageDigest, int reservationMb, int limitMb,
            String visibleTestCommand) {
        this.id = id;
        this.family = family;
        this.imageDigest = imageDigest;
        this.reservationMb = reservationMb;
        this.limitMb = limitMb;
        this.visibleTestCommand = visibleTestCommand;
        this.status = StackProfileStatus.ACTIVE;
    }

    String id() {
        return id;
    }

    String family() {
        return family;
    }
}
