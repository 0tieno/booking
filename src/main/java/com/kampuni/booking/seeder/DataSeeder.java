package com.kampuni.booking.seeder;

import com.kampuni.booking.domain.BookingPaymentStatus;
import com.kampuni.booking.domain.BookingStatus;
import com.kampuni.booking.domain.PaymentMethod;
import com.kampuni.booking.domain.PaymentStatus;
import com.kampuni.booking.domain.UserRole;
import com.kampuni.booking.domain.WaitlistStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Populates the database with synthetic data for benchmarking.
 *
 * <h2>Why raw {@link JdbcTemplate} instead of Hibernate {@code persist()}?</h2>
 * At 5M booking rows, the dirty-checking / first-level-cache cost of
 * {@code EntityManager.persist()} dominates wall-clock time (~30 min per
 * million). Raw JDBC batch inserts complete the same workload in seconds and
 * exercise the actual write path that Phase 3's stress test will hit.
 *
 * <h2>Why Virtual Threads?</h2>
 * Each shard owns one connection and one prepared-statement batch. Virtual
 * threads make blocking JDBC calls cheap enough that we can run dozens of
 * shards concurrently without OS thread exhaustion — this is the same
 * concurrency model later phases will use under real load.
 *
 * <h2>Idempotency</h2>
 * The runner skips any table that already has rows. Re-running the app does
 * not re-seed; truncate manually if you need a fresh dataset.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataSeeder implements ApplicationRunner {

    private static final String[] FIRST_NAMES = {
            "Ali","Wanjiru","Otieno","Kamau","Achieng","Mwangi","Akinyi","Njoroge",
            "Wambui","Kiptoo","Cherono","Mutua","Naliaka","Ouma","Chebet","Maina"
    };
    private static final String[] LAST_NAMES = {
            "Kariuki","Onyango","Wekesa","Kimani","Hassan","Njuguna","Mohamed",
            "Mutiso","Korir","Wafula","Otieno","Ngugi","Cheruiyot","Abdalla"
    };
    private static final String[] CITIES = {
            "Nairobi","Mombasa","Kisumu","Nakuru","Eldoret","Thika","Malindi","Kakamega"
    };
    private static final String[] VENUE_PREFIXES = {
            "The","Royal","Grand","Sunset","Riverside","Hilltop","Ocean","Garden"
    };
    private static final String[] VENUE_SUFFIXES = {
            "Hall","Arena","Plaza","Lounge","Pavilion","Stage","Court","Theatre"
    };

    private final SeederProperties props;
    private final JdbcTemplate jdbc;

    // ─────────────────────────────────────────────────────────────────────
    // PUBLIC API — newspaper top
    // ─────────────────────────────────────────────────────────────────────

    @Override
    public void run(ApplicationArguments args) {
        if (!props.enabled()) {
            log.info("Seeder auto-run disabled (app.seeder.enabled=false). Trigger manually via POST /internal/seed.");
            return;
        }
        seed();
    }

    /** Public, profile-independent entry point used by both the auto-runner and {@link SeederController}. */
    public void seed() {
        log.info("Seeder starting users={} venues={} bookings={} payments={} waitlist={} batch={} parallelism={}",
                props.users(), props.venues(), props.bookings(),
                props.payments(), props.waitlistEntries(), props.batchSize(), props.parallelism());

        long t0 = System.currentTimeMillis();

        List<UUID> userIds  = seedUsers();
        List<UUID> venueIds = seedVenues();
        List<UUID> bookingIds = seedBookings(userIds, venueIds);
        seedPayments(userIds, bookingIds);
        seedWaitlist(userIds, venueIds);

        log.info("✅ Seeding complete in {} ms", System.currentTimeMillis() - t0);
    }

    // ─────────────────────────────────────────────────────────────────────
    // PRIVATE — table-by-table
    // ─────────────────────────────────────────────────────────────────────

    private List<UUID> seedUsers() {
        if (countOrSkip("users", props.users())) return loadIds("users");

        List<UUID> ids = new ArrayList<>(props.users());
        for (int i = 0; i < props.users(); i++) ids.add(UUID.randomUUID());

        runShardedInsert(
                ids,
                """
                INSERT INTO users (id, email, phone_number, role, full_name, location, age, loyalty_points, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (ps, idx, id) -> {
                    var rnd = ThreadLocalRandom.current();
                    Instant now = Instant.now();
                    String first = FIRST_NAMES[rnd.nextInt(FIRST_NAMES.length)];
                    String last  = LAST_NAMES[rnd.nextInt(LAST_NAMES.length)];

                    ps.setObject(1, id);
                    ps.setString(2, ("user" + idx + "_" + id.toString().substring(0, 8) + "@bookingos.test").toLowerCase());
                    ps.setString(3, "+2547" + String.format("%08d", rnd.nextInt(100_000_000)));
                    ps.setString(4, (idx % 1000 == 0 ? UserRole.ADMIN : UserRole.USER).name());
                    ps.setString(5, first + " " + last);
                    ps.setString(6, CITIES[rnd.nextInt(CITIES.length)]);
                    ps.setInt   (7, 18 + rnd.nextInt(60));
                    ps.setInt   (8, rnd.nextInt(10_000));
                    ps.setTimestamp(9,  Timestamp.from(now));
                    ps.setTimestamp(10, Timestamp.from(now));
                });

        log.info("  ↳ users seeded: {}", props.users());
        return ids;
    }

    private List<UUID> seedVenues() {
        if (countOrSkip("venues", props.venues())) return loadIds("venues");

        List<UUID> ids = new ArrayList<>(props.venues());
        for (int i = 0; i < props.venues(); i++) ids.add(UUID.randomUUID());

        runShardedInsert(
                ids,
                """
                INSERT INTO venues (id, name, location, capacity, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                (ps, idx, id) -> {
                    var rnd = ThreadLocalRandom.current();
                    Instant now = Instant.now();
                    String name = VENUE_PREFIXES[rnd.nextInt(VENUE_PREFIXES.length)]
                            + " " + CITIES[rnd.nextInt(CITIES.length)]
                            + " " + VENUE_SUFFIXES[rnd.nextInt(VENUE_SUFFIXES.length)]
                            + " #" + idx;

                    ps.setObject(1, id);
                    ps.setString(2, name);
                    ps.setString(3, CITIES[rnd.nextInt(CITIES.length)]);
                    ps.setInt   (4, 50 + rnd.nextInt(950));
                    ps.setTimestamp(5, Timestamp.from(now));
                    ps.setTimestamp(6, Timestamp.from(now));
                });

        log.info("  ↳ venues seeded: {}", props.venues());
        return ids;
    }

    private List<UUID> seedBookings(List<UUID> userIds, List<UUID> venueIds) {
        if (countOrSkip("bookings", props.bookings())) return loadIds("bookings");
        if (userIds.isEmpty() || venueIds.isEmpty()) {
            log.warn("Cannot seed bookings: users or venues are empty");
            return List.of();
        }

        List<UUID> ids = new ArrayList<>(props.bookings());
        for (int i = 0; i < props.bookings(); i++) ids.add(UUID.randomUUID());

        runShardedInsert(
                ids,
                """
                INSERT INTO bookings (id, idempotency_key, user_id, venue_id, start_time, end_time,
                                      status, payment_status, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (ps, idx, id) -> {
                    var rnd = ThreadLocalRandom.current();
                    Instant now = Instant.now();
                    Instant start = now.plus(rnd.nextLong(60 * 24 * 90), ChronoUnit.MINUTES); // up to 90 days out
                    Instant end   = start.plus(30L + rnd.nextLong(330), ChronoUnit.MINUTES);  // 30–360 min slot

                    ps.setObject(1, id);
                    ps.setObject(2, UUID.randomUUID()); // idempotency_key
                    ps.setObject(3, userIds.get(rnd.nextInt(userIds.size())));
                    ps.setObject(4, venueIds.get(rnd.nextInt(venueIds.size())));
                    ps.setTimestamp(5, Timestamp.from(start));
                    ps.setTimestamp(6, Timestamp.from(end));
                    ps.setString(7, randomBookingStatus(rnd).name());
                    ps.setString(8, randomBookingPaymentStatus(rnd).name());
                    ps.setTimestamp(9,  Timestamp.from(now));
                    ps.setTimestamp(10, Timestamp.from(now));
                });

        log.info("  ↳ bookings seeded: {}", props.bookings());
        return ids;
    }

    private void seedPayments(List<UUID> userIds, List<UUID> bookingIds) {
        if (countOrSkip("payments", props.payments())) return;
        if (userIds.isEmpty() || bookingIds.isEmpty()) {
            log.warn("Cannot seed payments: users or bookings are empty");
            return;
        }

        List<UUID> ids = new ArrayList<>(props.payments());
        for (int i = 0; i < props.payments(); i++) ids.add(UUID.randomUUID());

        runShardedInsert(
                ids,
                """
                INSERT INTO payments (id, user_id, booking_id, amount, currency, status, payment_method,
                                      transaction_ref, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (ps, idx, id) -> {
                    var rnd = ThreadLocalRandom.current();
                    Instant now = Instant.now();
                    BigDecimal amount = new BigDecimal(500 + rnd.nextInt(50_000)).setScale(4, java.math.RoundingMode.UNNECESSARY);

                    ps.setObject(1, id);
                    ps.setObject(2, userIds.get(rnd.nextInt(userIds.size())));
                    ps.setObject(3, bookingIds.get(rnd.nextInt(bookingIds.size())));
                    ps.setBigDecimal(4, amount);
                    ps.setString(5, "KES");
                    ps.setString(6, randomPaymentStatus(rnd).name());
                    ps.setString(7, randomPaymentMethod(rnd).name());
                    ps.setString(8, "TX-" + id.toString().replace("-", "").substring(0, 16).toUpperCase());
                    ps.setTimestamp(9,  Timestamp.from(now));
                    ps.setTimestamp(10, Timestamp.from(now));
                });

        log.info("  ↳ payments seeded: {}", props.payments());
    }

    private void seedWaitlist(List<UUID> userIds, List<UUID> venueIds) {
        if (countOrSkip("waitlist_entries", props.waitlistEntries())) return;
        if (userIds.isEmpty() || venueIds.isEmpty()) {
            log.warn("Cannot seed waitlist: users or venues are empty");
            return;
        }

        List<UUID> ids = new ArrayList<>(props.waitlistEntries());
        for (int i = 0; i < props.waitlistEntries(); i++) ids.add(UUID.randomUUID());

        runShardedInsert(
                ids,
                """
                INSERT INTO waitlist_entries (id, user_id, venue_id, loyalty_snapshot,
                                              requested_start, requested_end, joined_at, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """,
                (ps, idx, id) -> {
                    var rnd = ThreadLocalRandom.current();
                    Instant now   = Instant.now();
                    Instant start = now.plus(rnd.nextLong(60 * 24 * 30), ChronoUnit.MINUTES);
                    Instant end   = start.plus(30L + rnd.nextLong(330), ChronoUnit.MINUTES);

                    ps.setObject(1, id);
                    ps.setObject(2, userIds.get(rnd.nextInt(userIds.size())));
                    ps.setObject(3, venueIds.get(rnd.nextInt(venueIds.size())));
                    ps.setInt   (4, rnd.nextInt(10_000));
                    ps.setTimestamp(5, Timestamp.from(start));
                    ps.setTimestamp(6, Timestamp.from(end));
                    ps.setTimestamp(7, Timestamp.from(now));
                    ps.setString(8, WaitlistStatus.WAITING.name());
                });

        log.info("  ↳ waitlist entries seeded: {}", props.waitlistEntries());
    }

    // ─────────────────────────────────────────────────────────────────────
    // PRIVATE — sharded virtual-thread executor
    // ─────────────────────────────────────────────────────────────────────

    private void runShardedInsert(List<UUID> ids, String sql, RowBinder binder) {
        int shardSize = Math.max(1, ids.size() / props.parallelism());
        try (ExecutorService exec = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (int from = 0; from < ids.size(); from += shardSize) {
                int to = Math.min(from + shardSize, ids.size());
                List<UUID> shard = ids.subList(from, to);
                int shardOffset = from;
                futures.add(exec.submit(() -> insertShard(shard, shardOffset, sql, binder)));
            }
            for (Future<?> f : futures) f.get();
        } catch (Exception e) {
            throw new IllegalStateException("Sharded insert failed", e);
        }
    }

    private void insertShard(List<UUID> shard, int globalOffset, String sql, RowBinder binder) {
        for (int from = 0; from < shard.size(); from += props.batchSize()) {
            int to = Math.min(from + props.batchSize(), shard.size());
            final List<UUID> chunk = shard.subList(from, to);
            final int chunkOffset = globalOffset + from;
            jdbc.batchUpdate(sql, new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
                @Override
                public void setValues(java.sql.PreparedStatement ps, int i) throws java.sql.SQLException {
                    binder.bind(ps, chunkOffset + i, chunk.get(i));
                }
                @Override
                public int getBatchSize() {
                    return chunk.size();
                }
            });
        }
    }

    @FunctionalInterface
    private interface RowBinder {
        void bind(java.sql.PreparedStatement ps, int idx, UUID id) throws java.sql.SQLException;
    }

    // ─────────────────────────────────────────────────────────────────────
    // PRIVATE — helpers
    // ─────────────────────────────────────────────────────────────────────

    /** Returns true if the table is already populated (skip seeding). */
    private boolean countOrSkip(String table, int target) {
        if (target <= 0) {
            log.info("  ↳ {} target=0, skipping", table);
            return true;
        }
        Long existing = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
        if (existing != null && existing > 0) {
            log.info("  ↳ {} already populated ({} rows), skipping", table, existing);
            return true;
        }
        return false;
    }

    private List<UUID> loadIds(String table) {
        return jdbc.query("SELECT id FROM " + table,
                (rs, rowNum) -> (UUID) rs.getObject(1));
    }

    private static BookingStatus randomBookingStatus(ThreadLocalRandom rnd) {
        int r = rnd.nextInt(100);
        if (r < 70) return BookingStatus.CONFIRMED;
        if (r < 90) return BookingStatus.PENDING;
        return BookingStatus.CANCELLED;
    }

    private static BookingPaymentStatus randomBookingPaymentStatus(ThreadLocalRandom rnd) {
        int r = rnd.nextInt(100);
        if (r < 70) return BookingPaymentStatus.PAID;
        if (r < 90) return BookingPaymentStatus.PENDING;
        return BookingPaymentStatus.FAILED;
    }

    private static PaymentStatus randomPaymentStatus(ThreadLocalRandom rnd) {
        int r = rnd.nextInt(100);
        if (r < 75) return PaymentStatus.SUCCESS;
        if (r < 90) return PaymentStatus.PENDING;
        return PaymentStatus.FAILED;
    }

    private static PaymentMethod randomPaymentMethod(ThreadLocalRandom rnd) {
        int r = rnd.nextInt(100);
        if (r < 70) return PaymentMethod.MPESA;
        if (r < 90) return PaymentMethod.CARD;
        return PaymentMethod.BANK;
    }

    /**
     * Companion configuration class enabling {@link SeederProperties} binding.
     * Kept inside the seeder package so the seeder is self-contained.
     */
    @Configuration
    @EnableConfigurationProperties(SeederProperties.class)
    static class SeederConfig { }
}





