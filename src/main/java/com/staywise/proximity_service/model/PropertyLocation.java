package com.staywise.proximity_service.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.locationtech.jts.geom.Point;


import java.time.LocalDateTime;

@Entity
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "property_locations")
public class PropertyLocation {

    @Id
    @Column(name = "property_id")
    private Long propertyId;

    @JdbcTypeCode(SqlTypes.GEOMETRY)
    @Column(name = "location", nullable = false, columnDefinition = "POINT")
    private Point location;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(length = 12)
    private String geohash;


}
