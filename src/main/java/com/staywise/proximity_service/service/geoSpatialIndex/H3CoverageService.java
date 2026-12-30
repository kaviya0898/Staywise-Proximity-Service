
package com.staywise.proximity_service.service.geoSpatialIndex;

import com.uber.h3core.H3Core;
import com.uber.h3core.util.GeoCoord;
import lombok.RequiredArgsConstructor;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.operation.union.UnaryUnionOp;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.geotools.api.referencing.crs.CoordinateReferenceSystem;
import org.geotools.api.referencing.operation.MathTransform;
import java.util.ArrayList;
import java.util.List;
import org.geotools.referencing.CRS;
import org.geotools.geometry.jts.JTS;

@Service
@RequiredArgsConstructor
public class H3CoverageService {

    // H3Core is not a Spring bean - create it via its factory method.
    private final H3Core h3;

    private final GeometryFactory geometryFactory =
            new GeometryFactory();

    private static final int MAX_K = 20;

    @Value("${DEFAULT_GEOSPATIAL_RESOLUTION}")
    private int resolution;

    // Must stay in sync with AmenityOrchestratorService's
    // ${AMENITY_SEARCH_RADIUS_M} so the coverage polygon always
    // matches the real search radius.
    @Value("${AMENITY_SEARCH_RADIUS_M:3000}")
    private int searchRadiusMeters;

    /**
     * Convenience entry point: computes the home H3 cell for the given
     * coordinates at the configured resolution, then returns the full
     * set of cells (home + intersecting neighbours) whose union covers
     * the MAX_RADIUS_KM circle around the point.
     */
    public List<String> findCoverageCells(double latitude, double longitude) throws Exception {
        String homeCell = h3.geoToH3Address(latitude, longitude, resolution);
        return findRequiredCells(homeCell, latitude, longitude);
    }

    // Step 1: Dynamically select CRS
    private MathTransform getDynamicTransform(
            double latitude,
            double longitude) throws Exception {

        int zone = (int) Math.floor(
                (longitude + 180) / 6
        ) + 1;

        zone = Math.max(1, Math.min(60, zone));

        int epsg = latitude >= 0
                ? 32600 + zone
                : 32700 + zone;

        CoordinateReferenceSystem source =
                CRS.decode("EPSG:4326", true);

        CoordinateReferenceSystem target =
                CRS.decode("EPSG:" + epsg, true);

        return CRS.findMathTransform(
                source, target, true
        );
    }

    // Step 2: Create 3 km search circle
    private Geometry createSearchCircle(
            double latitude,
            double longitude,
            MathTransform transform) throws Exception {

        Point propertyPoint =
                geometryFactory.createPoint(
                        new Coordinate(longitude, latitude)
                );

        Geometry projectedPoint = JTS.transform(propertyPoint, transform);

        return projectedPoint.buffer(
                searchRadiusMeters,
                64
        );
    }

    // Step 3: Convert H3 cell into polygon
    private Geometry getHexagonPolygon(
            String cell,
            MathTransform transform) throws Exception {

        List<GeoCoord> boundary = h3.h3ToGeoBoundary(cell);

        Coordinate[] coordinates =
                new Coordinate[boundary.size() + 1];

        for (int i = 0; i < boundary.size(); i++) {

            GeoCoord point = boundary.get(i);

            coordinates[i] = new Coordinate(
                    point.lng,
                    point.lat
            );
        }

        // Close the polygon
        coordinates[boundary.size()] =
                coordinates[0];

        Polygon polygon =
                geometryFactory.createPolygon(coordinates);

        return JTS.transform(polygon, transform);
    }

    // Step 4: Dynamically find required H3 cells
    public List<String> findRequiredCells(
            String currentCell,
            double latitude,
            double longitude) throws Exception {

        // 1. Get coordinate transformation
        MathTransform transform =
                getDynamicTransform(latitude, longitude);

        // 2. Construct 3 km search circle
        Geometry searchCircle =
                createSearchCircle(latitude, longitude, transform);

        int k = 0;

        while (k <= MAX_K) {

            // 3. Get home cell + neighbouring cells
            List<String> cells = h3.kRing(currentCell, k);

            List<Geometry> cellPolygons = new ArrayList<>();

            // 4. Convert every H3 cell into a polygon
            for (String cell : cells) {

                Geometry polygon =
                        getHexagonPolygon(cell, transform);

                cellPolygons.add(polygon);
            }

            // 5. Combine candidate cell polygons
            Geometry hexagonUnion =
                    UnaryUnionOp.union(cellPolygons);

            // 6. Check whether candidate cells cover the search circle
            if (hexagonUnion.covers(searchCircle)) {

                List<String> requiredCells = new ArrayList<>();

                // 7. Select only cells intersecting the 3 km circle
                for (int i = 0; i < cells.size(); i++) {

                    if (cellPolygons.get(i).intersects(searchCircle)) {
                        requiredCells.add(cells.get(i));
                    }
                }

                return requiredCells;
            }

            // 8. Expand the neighbouring rings
            k++;
        }

        throw new IllegalStateException(
                "Unable to achieve 3 km coverage within max k"
        );
    }
}
