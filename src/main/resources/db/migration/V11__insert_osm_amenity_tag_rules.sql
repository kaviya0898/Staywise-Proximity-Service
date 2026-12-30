
INSERT INTO provider_amenity_tag_rules
    (category_id, provider, rule_group, tag_key, tag_value)

SELECT
    ac.category_id,
    'OSM',
    rules.rule_group,
    rules.tag_key,
    rules.tag_value
FROM (
    SELECT 'HOSPITAL' AS category_name, 1 AS rule_group, 'amenity' AS tag_key, 'hospital' AS tag_value
    UNION ALL SELECT 'HOSPITAL', 2, 'amenity', 'clinic'

    UNION ALL SELECT 'SCHOOL', 1, 'amenity', 'school'
    UNION ALL SELECT 'SCHOOL', 2, 'amenity', 'kindergarten'

    UNION ALL SELECT 'COLLEGE', 1, 'amenity', 'college'
    UNION ALL SELECT 'COLLEGE', 2, 'amenity', 'university'

    UNION ALL SELECT 'SUPERMARKET', 1, 'shop', 'supermarket'

    UNION ALL SELECT 'METRO', 1, 'railway', 'station'
    UNION ALL SELECT 'METRO', 1, 'station', 'subway'
    UNION ALL SELECT 'METRO', 2, 'railway', 'subway_entrance'

    UNION ALL SELECT 'BUS_STOP', 1, 'highway', 'bus_stop'
    UNION ALL SELECT 'BUS_STOP', 2, 'public_transport', 'platform'

    UNION ALL SELECT 'RAILWAY_STATION', 1, 'railway', 'station'
    UNION ALL SELECT 'RAILWAY_STATION', 2, 'public_transport', 'station'

    UNION ALL SELECT 'PARK', 1, 'leisure', 'park'

    UNION ALL SELECT 'PHARMACY', 1, 'amenity', 'pharmacy'
    UNION ALL SELECT 'PHARMACY', 2, 'shop', 'chemist'

    UNION ALL SELECT 'RESTAURANT', 1, 'amenity', 'restaurant'

    UNION ALL SELECT 'GYM', 1, 'leisure', 'fitness_centre'
    UNION ALL SELECT 'GYM', 2, 'leisure', 'sports_centre'

    UNION ALL SELECT 'BANK', 1, 'amenity', 'bank'
    UNION ALL SELECT 'ATM', 1, 'amenity', 'atm'
    UNION ALL SELECT 'PETROL_STATION', 1, 'amenity', 'fuel'
    UNION ALL SELECT 'SHOPPING_MALL', 1, 'shop', 'mall'
) AS rules
JOIN amenity_categories ac
    ON ac.category_name = rules.category_name;
