package dev.trueseasons.migration;

import java.lang.reflect.*;
import java.util.*;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

/** Verify the real hydrator's count/deadline bounds without a server-sized callback. */
public final class IndexHydrationBudgetTests {
    private static int checks;
    private static void check(boolean condition, String label) { checks++; if (!condition) throw new AssertionError(label); }
    public static void main(String[] args) throws Exception {
        Class<?> unsafe = Class.forName("sun.misc.Unsafe"); Field singleton = unsafe.getDeclaredField("theUnsafe"); singleton.setAccessible(true);
        Object engine = unsafe.getMethod("allocateInstance",Class.class).invoke(singleton.get(null),ChunkMigrationEngine.class);
        var job = new ChunkMigrationEngine.Job(null); job.scanning = true;
        var occupied = new Long2ObjectOpenHashMap<BitSet>();
        for (int i = 0; i < 204_800; i++) {
            var pos = new ChunkPos(i, 0);
            job.diskKnown.add(pos);
            occupied.computeIfAbsent(RegionProgress.key(pos.regionX(), pos.regionZ()), ignored -> new BitSet()).set(i & 31);
        }
        var work = new ChunkMigrationEngine.IndexApply(true);
        job.indexing = work;
        work.outcome = new ChunkMigrationEngine.ScanOutcome(occupied, null);
        Method apply = ChunkMigrationEngine.class.getDeclaredMethod("applyIndex",ChunkMigrationEngine.Job.class,long.class); apply.setAccessible(true);
        apply.invoke(engine,job,0L);
        check(!job.scanned && job.scanning && job.indexing == work, "Expired budget preserves pending index work");
        apply.invoke(engine,job,Long.MAX_VALUE);
        int remaining = 0; while (work.previous.hasNext()) { work.previous.next(); remaining++; }
        check(remaining == 204_800 - 1024, "One large-world hydration call examines at most 1024 records within its time allowance");
        check(!job.scanned && job.scanning, "Partial hydration cannot release migration or BlueMap readiness");
        apply.invoke(engine,job,Long.MAX_VALUE);
        check(job.scanned && !job.scanning && job.indexing == null, "Exhausted phases release readiness only after completion");
        check(job.diskKnown.size() == 204_800, "Present saved terrain is not removed by bounded pruning");
        incrementalReadiness(engine, apply);
        periodicReadiness(engine, apply);
        System.out.println("Index hydration budget tests passed: " + checks + " assertions");
    }

    private static void incrementalReadiness(Object engine, Method apply) throws Exception {
        var job = new ChunkMigrationEngine.Job(null);
        job.beginScan(1);
        var work = new ChunkMigrationEngine.IndexApply(false);
        job.indexing = work;
        work.totalRegions = 3;
        List<ChunkPos> terrain = new ArrayList<>();
        for (int z = 0; z < 32; z++) for (int x = 0; x < 32; x++) {
            var pos = new ChunkPos(x, z);
            terrain.add(pos);
            job.observeIndexed(pos, true);
            job.markComplete(pos);
        }
        work.publish(new GeneratedChunkIndex.RegionSnapshot(new RegionWorkQueue.Region(0,0),
                new GeneratedChunkIndex.Snapshot(terrain,List.of(),Map.of(),Map.of()), new BitSet(),true));
        check(job.savedProgress(false).contains("1 / 3 read"), "A partial disk scan reports the count before the world is ready");
        apply.invoke(engine, job, Long.MAX_VALUE);
        check(!job.regionReady(0,0), "A read region cannot render while its records are still being applied");
        apply.invoke(engine, job, Long.MAX_VALUE);
        check(job.regionReady(0,0) && !job.regionReady(1,0) && !job.scanned,
                "A fully checked, finished region can render while later regions remain undiscovered");
        var outstanding = new ChunkPos(32,0);
        work.publish(new GeneratedChunkIndex.RegionSnapshot(new RegionWorkQueue.Region(1,0),
                new GeneratedChunkIndex.Snapshot(List.of(outstanding),List.of(),Map.of(),Map.of()), new BitSet(),true));
        work.publish(new GeneratedChunkIndex.RegionSnapshot(new RegionWorkQueue.Region(2,0),
                new GeneratedChunkIndex.Snapshot(List.of(),List.of(),Map.of(),Map.of()), new BitSet(),false));
        apply.invoke(engine, job, Long.MAX_VALUE);
        check(!job.regionReady(1,0) && !job.regionReady(2,0), "Unfinished terrain and a region modified during reading stay gated");
        job.markComplete(outstanding);
        check(job.regionReady(1,0), "Finishing known work releases the verified region");
        job.observeIndexed(new ChunkPos(33,0), true);
        check(!job.regionReady(1,0), "A new live chunk immediately closes a previously verified region");
        job.reset();
        check(!job.regionReady(0,0), "Starting a new terrain target discards the old scan's verification");
    }

    private static void periodicReadiness(Object engine, Method apply) throws Exception {
        var job = new ChunkMigrationEngine.Job(null);
        job.scanned = true;
        job.completed = true;
        job.beginScan(1);
        var scan = new ChunkMigrationEngine.IndexApply(false);
        job.indexing = scan;
        scan.totalRegions = 2;
        check(job.reportedFinished() && !job.regionReady(0, 0),
                "A periodic scan preserves the completed terrain status while holding unverified map regions");
        scan.publish(new GeneratedChunkIndex.RegionSnapshot(new RegionWorkQueue.Region(0, 0),
                new GeneratedChunkIndex.Snapshot(List.of(), List.of(), Map.of(), Map.of()), new BitSet(), true));
        apply.invoke(engine, job, Long.MAX_VALUE);
        check(job.reportedFinished() && job.regionReady(0, 0) && !job.regionReady(1, 0),
                "A periodic scan reopens verified map regions without waiting for the whole world");
    }
}
