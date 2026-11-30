package com.beacon.incidents.repository;

import com.beacon.incidents.domain.Postmortem;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostmortemRepository extends JpaRepository<Postmortem, UUID> {
}