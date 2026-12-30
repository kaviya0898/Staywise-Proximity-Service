package com.staywise.proximity_service.model;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Table(
        name = "provider_amenity_tag_rules",
        indexes = {
                @Index(
                        name = "idx_provider_category",
                        columnList = "provider, category_id"
                )
        }
)
public class ProviderAmenityTagRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", nullable = false)
    private AmenityCategories category;

    @Column(name = "provider", nullable = false, length = 30)
    private String provider;

    @Column(name = "rule_group", nullable = false)
    private Integer ruleGroup;

    @Column(name = "tag_key", nullable = false, length = 100)
    private String tagKey;

    @Column(name = "tag_value", nullable = false, length = 100)
    private String tagValue;

    @Column(name = "active", nullable = false)
    private Boolean active = true;


}
