package com.rentador.vehicle.internal;

import com.rentador.shared.geo.GeoSupport;
import com.rentador.shared.id.IdGenerator;
import com.rentador.vehicle.Drivetrain;
import com.rentador.vehicle.Vehicle;
import com.rentador.vehicle.VehicleClass;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Seeds a fleet of vehicles (with classes and photos) in dev so the vehicle, booking and
 * availability APIs have realistic data to work against locally. Idempotent: skips entirely
 * once any vehicle exists.
 */
@Configuration
@Profile("dev")
public class VehicleSeeder {

    private static final Logger log = LoggerFactory.getLogger(VehicleSeeder.class);

    /** The single Phase 1 zone seeded in V5__zone.sql (Triangle, Raleigh-Durham NC). */
    private static final UUID TRIANGLE_ZONE_ID =
        UUID.fromString("018f0000-0000-7000-8000-000000000001");
    private static final double TRIANGLE_LNG = -78.78;
    private static final double TRIANGLE_LAT = 35.90;
    /** Jitter radius (degrees) around the zone center; ~0.1 deg is a few miles. */
    private static final double JITTER = 0.1;

    private static final String LICENSE_STATE = "NC";
    private static final int PHOTOS_PER_VEHICLE = 5;

    @Bean
    ApplicationRunner seedVehicleFleet(
        VehicleRepository vehicles,
        VehicleClassRepository classes,
        VehiclePhotoRepository photos,
        IdGenerator idGenerator,
        Clock clock) {
        return args -> seed(vehicles, classes, photos, idGenerator, clock);
    }

    void seed(
        VehicleRepository vehicles,
        VehicleClassRepository classes,
        VehiclePhotoRepository photos,
        IdGenerator idGenerator,
        Clock clock) {
        if (vehicles.count() > 0) {
            return;
        }

        Classes c = ensureClasses(classes, idGenerator);

        // (classId, class photo pool, make/model pool, distribution count)
        List<Spec> specs =
            List.of(
                new Spec(c.economy, ECONOMY_PHOTOS, ECONOMY_MODELS, 30),
                new Spec(c.suv, SUV_PHOTOS, SUV_MODELS, 10),
                new Spec(c.luxury, LUXURY_PHOTOS, LUXURY_MODELS, 5),
                new Spec(c.ev, EV_PHOTOS, EV_MODELS, 5));

        // Deterministic so VINs / plates / jitter are stable across re-seeds of a fresh DB.
        Random rnd = new Random(20260525L);
        String[] colors = {"White", "Black", "Silver", "Gray", "Blue", "Red"};
        int plateSeq = 1000;
        int created = 0;

        for (Spec spec : specs) {
            for (int i = 0; i < spec.count; i++) {
                String[] mm = spec.models[i % spec.models.length];
                String make = mm[0];
                String model = mm[1];
                int year = 2021 + rnd.nextInt(5); // 2021..2025
                String color = colors[rnd.nextInt(colors.length)];
                String vin = "MTDR%05d%s".formatted(created, randomVinTail(rnd));
                String plate = "NC%05d".formatted(++plateSeq);

                Vehicle vehicle =
                    new Vehicle(
                        idGenerator.newId(),
                        vin,
                        plate,
                        LICENSE_STATE,
                        make,
                        model,
                        year,
                        color,
                        spec.classId,
                        TRIANGLE_ZONE_ID,
                        LocalDate.now(clock).minusDays(rnd.nextInt(365)),
                        null,
                        null);
                vehicle.updateTelematicsSnapshot(jitteredLocation(rnd), null, null, null, null);
                vehicles.save(vehicle);

                photos.saveAll(buildPhotos(vehicle.getId(), spec.photoPool, idGenerator, clock));
                created++;
            }
        }

        log.warn("Seeded {} dev vehicles ({} photos each) — dev profile only.", created, PHOTOS_PER_VEHICLE);
    }

    private List<VehiclePhoto> buildPhotos(
        UUID vehicleId, String[] photoPool, IdGenerator idGenerator, Clock clock) {
        String[] labels = {"exterior", "front", "rear", "interior", "dashboard"};
        List<VehiclePhoto> result = new ArrayList<>(photoPool.length);
        for (int n = 0; n < photoPool.length; n++) {
            // photoPool holds full image URLs. Slot 0 is the class representative (is_primary);
            // the rest form the gallery, shown in order (surfaced via photoUrls).
            result.add(
                new VehiclePhoto(
                    idGenerator.newId(),
                    vehicleId,
                    photoPool[n],
                    labels[n % labels.length],
                    n == 0,
                    n,
                    clock.instant()));
        }
        return result;
    }

    private Classes ensureClasses(VehicleClassRepository classes, IdGenerator idGenerator) {
        if (classes.count() > 0) {
            // Reuse existing classes by name so the seeder composes with any prior class setup.
            return new Classes(
                classId(classes, "Economy"),
                classId(classes, "SUV"),
                classId(classes, "Luxury"),
                classId(classes, "EV"));
        }
        UUID economy =
            save(classes, idGenerator, "Economy", "Compact, fuel-efficient everyday car.", 5, 2, Drivetrain.ICE, 4500, 0);
        UUID suv =
            save(classes, idGenerator, "SUV", "Spacious sport utility for families and cargo.", 5, 4, Drivetrain.ICE, 7500, 1);
        UUID luxury =
            save(classes, idGenerator, "Luxury", "Premium executive sedan with high-end finishes.", 5, 3, Drivetrain.ICE, 14000, 2);
        UUID ev =
            save(classes, idGenerator, "EV", "All-electric, zero-emission vehicle.", 5, 2, Drivetrain.EV, 9000, 3);
        return new Classes(economy, suv, luxury, ev);
    }

    private UUID save(
        VehicleClassRepository classes,
        IdGenerator idGenerator,
        String name,
        String description,
        int seats,
        int luggageCapacity,
        Drivetrain drivetrain,
        long baseDailyRateCents,
        int sortOrder) {
        return classes
            .save(
                new VehicleClass(
                    idGenerator.newId(),
                    name,
                    description,
                    seats,
                    luggageCapacity,
                    drivetrain,
                    baseDailyRateCents,
                    sortOrder))
            .getId();
    }

    private UUID classId(VehicleClassRepository classes, String name) {
        return classes.findAll().stream()
            .filter(vc -> vc.getName().equals(name))
            .map(VehicleClass::getId)
            .findFirst()
            .orElseThrow(() -> new IllegalStateException("Expected vehicle class missing: " + name));
    }

    private org.locationtech.jts.geom.Point jitteredLocation(Random rnd) {
        double lng = TRIANGLE_LNG + (rnd.nextDouble() * 2 - 1) * JITTER;
        double lat = TRIANGLE_LAT + (rnd.nextDouble() * 2 - 1) * JITTER;
        return GeoSupport.point(lng, lat);
    }

    private String randomVinTail(Random rnd) {
        // 8 chars from the legal VIN alphabet (no I, O, Q) to pad to a plausible 17-char VIN.
        String alphabet = "ABCDEFGHJKLMNPRSTUVWXYZ0123456789";
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 8; i++) {
            sb.append(alphabet.charAt(rnd.nextInt(alphabet.length())));
        }
        return sb.toString();
    }

    private record Spec(UUID classId, String[] photoPool, String[][] models, int count) {}

    private record Classes(UUID economy, UUID suv, UUID luxury, UUID ev) {}

    // ---- Car image pools (full image URLs) ----
    //
    // Each pool is a curated, VISUALLY-VERIFIED set of class-appropriate car photos. A vehicle
    // gets pool[0..n] in order, so slot 0 (is_primary) is the class representative and the
    // gallery (surfaced via AvailableClassResponse.photoUrls) shows exactly these images.
    // Sources: images.unsplash.com direct CDN crops (stable, high quality) for classes with good
    // coverage; loremflickr.com make/model keyword photos (?lock pins a deterministic image) for
    // mainstream Economy/SUV shots Unsplash lacked. All verified 200 + correct subject.
    private static final String UNSPLASH = "https://images.unsplash.com/photo-%s?w=800&h=600&fit=crop";

    // Economy: mainstream compact/midsize cars.
    private static final String[] ECONOMY_PHOTOS = {
        UNSPLASH.formatted("1541899481282-d53bffe3c35d"), // blue VW Polo (representative)
        "https://loremflickr.com/800/600/honda,civic/all?lock=7", // Honda Civic
        "https://loremflickr.com/800/600/hyundai,elantra/all?lock=7", // Hyundai Elantra
        "https://loremflickr.com/800/600/nissan,sentra/all?lock=7", // Nissan Sentra
        "https://loremflickr.com/800/600/toyota,corolla/all?lock=7", // Toyota Corolla
    };

    // SUV: SUVs / crossovers.
    private static final String[] SUV_PHOTOS = {
        UNSPLASH.formatted("1519641471654-76ce0107ad1b"), // Honda CR-V (representative)
        UNSPLASH.formatted("1533473359331-0135ef1b58bf"), // Ford Expedition
        "https://loremflickr.com/800/600/toyota,rav4/all?lock=7", // Toyota RAV4
        "https://loremflickr.com/800/600/ford,explorer/all?lock=7", // Ford Explorer
        "https://loremflickr.com/800/600/chevrolet,equinox/all?lock=7", // Chevy Equinox
    };

    // Luxury: premium executive / performance cars.
    private static final String[] LUXURY_PHOTOS = {
        UNSPLASH.formatted("1555215695-3004980ad54e"), // BMW 5 Series (representative)
        UNSPLASH.formatted("1583121274602-3e2820c69888"), // Ferrari LaFerrari
        UNSPLASH.formatted("1503736334956-4c8f8e92946d"), // Ferrari 458
        UNSPLASH.formatted("1492144534655-ae79c964c9d7"), // Chevrolet Camaro ZL1
        UNSPLASH.formatted("1494976388531-d1058494cdd8"), // Ford Mustang Shelby
    };

    // EV: electric cars.
    private static final String[] EV_PHOTOS = {
        UNSPLASH.formatted("1560958089-b8a1929cea89"), // Tesla Model 3 (representative)
        UNSPLASH.formatted("1617788138017-80ad40651399"), // Tesla Roadster
        UNSPLASH.formatted("1571127236794-81c0bbfe1ce3"), // Tesla Model 3, coastal
        UNSPLASH.formatted("1593941707882-a5bba14938c7"), // EV charging
    };

    private static final String[][] ECONOMY_MODELS = {
        {"Toyota", "Corolla"},
        {"Honda", "Civic"},
        {"Nissan", "Sentra"},
        {"Hyundai", "Elantra"},
        {"Kia", "Forte"},
        {"Mazda", "Mazda3"},
        {"Volkswagen", "Jetta"},
        {"Toyota", "Camry"},
    };

    private static final String[][] SUV_MODELS = {
        {"Toyota", "RAV4"},
        {"Honda", "CR-V"},
        {"Ford", "Explorer"},
        {"Chevrolet", "Equinox"},
        {"Mazda", "CX-5"},
    };

    private static final String[][] LUXURY_MODELS = {
        {"BMW", "5 Series"},
        {"Mercedes-Benz", "E-Class"},
        {"Audi", "A6"},
        {"Lexus", "ES"},
        {"Genesis", "G80"},
    };

    private static final String[][] EV_MODELS = {
        {"Tesla", "Model 3"},
        {"Tesla", "Model Y"},
        {"Chevrolet", "Bolt EV"},
        {"Nissan", "Leaf"},
        {"Ford", "Mustang Mach-E"},
    };
}
