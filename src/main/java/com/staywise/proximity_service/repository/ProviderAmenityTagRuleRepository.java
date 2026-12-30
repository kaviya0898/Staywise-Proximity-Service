package com.staywise.proximity_service.repository;

import com.staywise.proximity_service.model.ProviderAmenityTagRule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProviderAmenityTagRuleRepository  extends JpaRepository<ProviderAmenityTagRule, Long> {

    List<ProviderAmenityTagRule> findByProviderAndActiveTrue(
            String provider
    );
}
