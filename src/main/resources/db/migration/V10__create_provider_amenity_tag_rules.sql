CREATE TABLE provider_amenity_tag_rules (
    id BIGINT NOT NULL AUTO_INCREMENT,
    category_id BIGINT NOT NULL,
    provider VARCHAR(30) NOT NULL,
    rule_group INT NOT NULL,
    tag_key VARCHAR(100) NOT NULL,
    tag_value VARCHAR(100) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,

    PRIMARY KEY (id),

    CONSTRAINT fk_provider_tag_category
        FOREIGN KEY (category_id)
        REFERENCES amenity_categories(category_id),

    INDEX idx_provider_category (
        provider,
        category_id
    )
);