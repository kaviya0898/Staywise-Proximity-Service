
package com.staywise.proximity_service.service;

import com.staywise.proximity_service.model.ProviderAmenityTagRule;
import com.staywise.proximity_service.repository.ProviderAmenityTagRuleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProviderAmenityTagRuleService {

    private final ProviderAmenityTagRuleRepository repository;

    @Transactional(readOnly = true)
    public Map<Long, Map<Integer, List<ProviderAmenityTagRule>>>
    getRulesGroupedByCategory(String provider) {

        List<ProviderAmenityTagRule> rules =
                repository.findByProviderAndActiveTrue(provider);

        return rules.stream()
                .collect(Collectors.groupingBy(
                        rule -> rule.getCategory().getCategoryId(),
                        Collectors.groupingBy(
                                ProviderAmenityTagRule::getRuleGroup
                        )
                ));
    }
}
