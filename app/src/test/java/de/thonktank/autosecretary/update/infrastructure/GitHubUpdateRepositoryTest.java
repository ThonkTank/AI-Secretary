package de.thonktank.autosecretary.update.infrastructure;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import de.thonktank.autosecretary.update.application.VerifiedUpdate;
import de.thonktank.autosecretary.update.domain.PackageEvidence;
import de.thonktank.autosecretary.update.domain.ReleaseMetadata;
import de.thonktank.autosecretary.update.domain.UpdateCheckResult;
import de.thonktank.autosecretary.update.domain.UpdateFailure;
import de.thonktank.autosecretary.update.domain.UpdateInfo;
import de.thonktank.autosecretary.update.domain.UpdateTrustPolicy;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {26, 35})
public final class GitHubUpdateRepositoryTest {
    private static final String PACKAGE = "de.thonktank.autosecretary";
    private static final String SIGNER = repeat('a', 64);
    private static final String COMMIT = repeat('b', 40);
    private static final String FEED = "https://api.github.com/repos/ThonkTank/AI-Secretary/releases?per_page=30";
    private static final String METADATA_URL = "https://github.com/metadata";
    private static final String APK_URL = "https://github.com/app";

    @Rule public final TemporaryFolder temporary = new TemporaryFolder();

    @Test public void checkSelectsHighestCompatibleStableRelease() throws Exception {
        byte[] apk = "signed-apk".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(1_000_101L, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 1_000_101L, PACKAGE, SIGNER));

        UpdateCheckResult result = repository.check();
        UpdateInfo update = result.availableUpdate();

        assertTrue(result.isAvailable());
        assertEquals(1_000_101L, update.versionCode);
        assertEquals("0.2.1", update.versionName);
        assertEquals(apk.length, update.sizeBytes);
    }

    @Test public void bridgeDiscoversModelApkAlongsideOldChannel() throws Exception {
        FakeHttp http = feed(9, new byte[]{1}, PACKAGE, SIGNER, COMMIT);
        String offline = new String(http.responses.get(FEED), StandardCharsets.UTF_8)
                .replace("forest-android-9", "forest-offline-9");
        http.responses.put(FEED, ("[{\"tag_name\":\"forest-android-8\"},"
                + offline.substring(1)).getBytes(StandardCharsets.UTF_8));
        String metadata = new String(http.responses.get(METADATA_URL), StandardCharsets.UTF_8)
                .replace("\"apkSizeBytes\":1", "\"apkSizeBytes\":639446688");
        http.responses.put(METADATA_URL, metadata.getBytes(StandardCharsets.UTF_8));
        UpdateInfo update = repository(http, new FakePackages(8, 9, PACKAGE, SIGNER))
                .check().availableUpdate();
        assertEquals(9, update.versionCode);
        assertEquals(639446688L, update.sizeBytes);
    }

    @Test public void checkReturnsCurrentWithoutACompatibilityReleaseOrNewerVersion()
            throws Exception {
        FakeHttp empty = new FakeHttp();
        empty.responses.put(FEED, "[]".getBytes(StandardCharsets.UTF_8));
        assertFalse(repository(empty, new FakePackages(2, 2, PACKAGE, SIGNER))
                .check().isAvailable());

        byte[] apk = "apk".getBytes(StandardCharsets.UTF_8);
        FakeHttp current = feed(2, apk, PACKAGE, SIGNER, COMMIT);
        assertFalse(repository(current, new FakePackages(2, 2, PACKAGE, SIGNER))
                .check().isAvailable());
        assertFalse(current.requestedMetadata);
    }

    @Test public void checkReturnsTypedPackageSignerAndCommitFailures() throws Exception {
        byte[] apk = "apk".getBytes(StandardCharsets.UTF_8);
        assertRejected(feed(5, apk, "wrong.package", SIGNER, COMMIT),
                UpdateFailure.Kind.INCOMPATIBLE_RELEASE);
        assertRejected(feed(5, apk, PACKAGE, repeat('c', 64), COMMIT),
                UpdateFailure.Kind.SIGNATURE_MISMATCH);
        assertRejected(feed(5, apk, PACKAGE, SIGNER, repeat('d', 40)),
                UpdateFailure.Kind.INVALID_RELEASE);
    }

    @Test public void checkRejectsUntrustedAssetBeforeAnyAssetRequest() throws Exception {
        FakeHttp http = new FakeHttp();
        String feed = "[{\"tag_name\":\"forest-android-5\",\"draft\":false,"
                + "\"prerelease\":false,\"target_commitish\":\"" + COMMIT
                + "\",\"assets\":[{\"name\":\"release-metadata.json\","
                + "\"browser_download_url\":\"https://attacker.example/metadata\"},"
                + "{\"name\":\"AutoSecretary.apk\",\"browser_download_url\":\""
                + APK_URL + "\"}]}]";
        http.responses.put(FEED, feed.getBytes(StandardCharsets.UTF_8));

        try {
            repository(http, new FakePackages(2, 5, PACKAGE, SIGNER)).check();
            fail("untrusted metadata host must be rejected");
        } catch (UpdateFailure error) {
            assertEquals(UpdateFailure.Kind.UNTRUSTED_HOST, error.kind());
        }
        assertFalse(http.requestedMetadata);
    }

    @Test public void downloadVerifiesHashPackageVersionAndSignerBeforeFinalizing()
            throws Exception {
        byte[] apk = "verified-signed-apk".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(1_000_201L, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 1_000_201L, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();

        VerifiedUpdate verified = repository.download(info, progress -> { });

        assertTrue(verified.apk.isFile());
        assertEquals("verified-signed-apk", new String(
                Files.readAllBytes(verified.apk.toPath()), StandardCharsets.UTF_8));
        assertFalse(new File(temporary.getRoot(), "update-1000201.partial").exists());
    }

    @Test public void failedDownloadIsRemovedAndTyped() throws Exception {
        byte[] expected = "expected".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, expected, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();
        http.download = "tampered".getBytes(StandardCharsets.UTF_8);

        try {
            repository.download(info, progress -> { });
            fail("tampered APK must be rejected");
        } catch (UpdateFailure error) {
            assertEquals(UpdateFailure.Kind.CHECKSUM_MISMATCH, error.kind());
            assertEquals(0, temporary.getRoot().listFiles().length);
        }
    }

    @Test public void failedSecondDownloadDoesNotDeleteAlreadyVerifiedCandidate()
            throws Exception {
        byte[] firstBytes = "first".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, firstBytes, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo first = repository.check().availableUpdate();
        VerifiedUpdate verified = repository.download(first, progress -> { });
        UpdateInfo second = UpdateInfo.from(ReleaseMetadata.create(10, "0.2.2",
                PACKAGE, "AutoSecretary.apk", 5,
                sha256("other".getBytes(StandardCharsets.UTF_8)), SIGNER, COMMIT), APK_URL);
        try {
            repository.download(second, progress -> { });
            fail("second download must fail verification");
        } catch (UpdateFailure error) {
            assertEquals(UpdateFailure.Kind.CHECKSUM_MISMATCH, error.kind());
        }
        assertTrue("earlier installer path must remain valid", verified.apk.isFile());
        assertEquals(sha256(firstBytes), sha256(Files.readAllBytes(verified.apk.toPath())));
    }

    @Test public void identicalCandidateIsReusedWithoutSecondHttpDownload()
            throws Exception {
        byte[] apk = "first".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();
        VerifiedUpdate first = repository.download(info, progress -> { });
        // Network content no longer matches; the valid private candidate is sufficient.
        http.download = "other".getBytes(StandardCharsets.UTF_8);
        VerifiedUpdate reused = repository.download(info, progress -> { });
        assertEquals(first.apk, reused.apk);
        assertEquals(1, http.downloads.get());
        assertEquals(sha256(apk), sha256(Files.readAllBytes(reused.apk.toPath())));
    }

    @Test public void conflictingStableReleaseCannotOverwriteVerifiedCandidate()
            throws Exception {
        byte[] apk = "first".getBytes(StandardCharsets.UTF_8);
        byte[] changed = "other".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        VerifiedUpdate first = repository.download(repository.check().availableUpdate(),
                progress -> { });
        UpdateInfo conflicting = UpdateInfo.from(ReleaseMetadata.create(9, "0.2.1",
                PACKAGE, "AutoSecretary.apk", changed.length,
                sha256(changed), SIGNER, COMMIT), APK_URL);
        http.download = changed;
        try {
            repository.download(conflicting, progress -> { });
            fail("different stable identity must be rejected");
        } catch (UpdateFailure error) {
            assertEquals(UpdateFailure.Kind.INVALID_RELEASE, error.kind());
        }
        assertEquals(sha256(apk), sha256(Files.readAllBytes(first.apk.toPath())));
    }

    @Test public void damagedBoundRestoreCanDownloadSameStableReleaseWithoutReplacingPath()
            throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        byte[] damaged = "forged".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();
        VerifiedUpdate earlier = repository.download(info, ignored -> { });
        Files.write(earlier.apk.toPath(), damaged);
        assertRevalidationFails(repository, info, earlier.apk, UpdateFailure.Kind.CHECKSUM_MISMATCH);

        // A new check and explicit download use the same release identity after restore failure.
        UpdateInfo offeredAgain = repository.check().availableUpdate();
        VerifiedUpdate recovered = repository.download(offeredAgain, ignored -> { });
        assertFalse("a previously handed-off path must never be replaced", earlier.apk.equals(recovered.apk));
        assertEquals(sha256(damaged), sha256(Files.readAllBytes(earlier.apk.toPath())));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(recovered.apk.toPath())));
        assertEquals(2, http.downloads.get());
        assertEquals(recovered.apk, repository.revalidate(offeredAgain, recovered.apk).apk);
        assertRevalidationFails(repository, offeredAgain, earlier.apk, UpdateFailure.Kind.CHECKSUM_MISMATCH);

        // A fresh repository recognizes the replacement's identity without a separate registry.
        GitHubUpdateRepository recreated = repository(http, new FakePackages(2, 9, PACKAGE, SIGNER));
        assertEquals(recovered.apk, recreated.download(offeredAgain, ignored -> { }).apk);
        assertEquals(2, http.downloads.get());
        UpdateInfo conflicting = UpdateInfo.from(ReleaseMetadata.create(9, "changed",
                PACKAGE, "AutoSecretary.apk", apk.length, sha256(apk), SIGNER, COMMIT), APK_URL);
        try {
            recreated.download(conflicting, ignored -> { });
            fail("recovery path must not weaken conflicting stable identity rejection");
        } catch (UpdateFailure error) {
            assertEquals(UpdateFailure.Kind.INVALID_RELEASE, error.kind());
        }
        assertEquals(2, http.downloads.get());

        // Repeated damage must not reuse either previously issued pathname.
        Files.write(recovered.apk.toPath(), damaged);
        VerifiedUpdate third = recreated.download(offeredAgain, ignored -> { });
        assertFalse(third.apk.equals(recovered.apk));
        assertFalse(third.apk.equals(earlier.apk));
        assertEquals(sha256(damaged), sha256(Files.readAllBytes(earlier.apk.toPath())));
        assertEquals(sha256(damaged), sha256(Files.readAllBytes(recovered.apk.toPath())));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(third.apk.toPath())));
        assertEquals(third.apk, recreated.revalidate(offeredAgain, third.apk).apk);
        assertEquals(third.apk, recreated.download(offeredAgain, ignored -> { }).apk);
        assertEquals(3, http.downloads.get());
    }

    @Test public void overlappingOwnersReuseOneVerifiedCandidate() throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();
        CountDownLatch firstAtVerification = new CountDownLatch(1);
        CountDownLatch allowFirstVerification = new CountDownLatch(1);
        AtomicReference<VerifiedUpdate> first = new AtomicReference<>();
        AtomicReference<VerifiedUpdate> second = new AtomicReference<>();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Thread a = new Thread(() -> {
            try {
                first.set(repository.download(info, progress -> {
                    if (progress != 99) return;
                    firstAtVerification.countDown();
                    try {
                        if (!allowFirstVerification.await(10, TimeUnit.SECONDS))
                            throw new AssertionError("verification not released");
                    } catch (InterruptedException error) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(error);
                    }
                }));
            } catch (Throwable error) { failure.compareAndSet(null, error); }
        });
        Thread b = new Thread(() -> {
            try { second.set(repository.download(info, progress -> { })); }
            catch (Throwable error) { failure.compareAndSet(null, error); }
        });
        a.start();
        try {
            assertTrue(firstAtVerification.await(5, TimeUnit.SECONDS));
            b.start();
            // Observe B blocked on A's monitor inside download, not just scheduled
            // before the call. A is still held immediately before byte verification.
            assertTrue("second worker must wait inside the same file transaction",
                    waitsForDownloadMonitor(b));
        } finally {
            allowFirstVerification.countDown();
            a.join(5000);
            b.join(5000);
        }
        assertFalse(a.isAlive());
        assertFalse(b.isAlive());
        if (failure.get() != null) throw new AssertionError(failure.get());
        assertEquals(first.get().apk, second.get().apk);
        assertEquals(1, http.downloads.get());
        assertEquals(sha256(apk), sha256(Files.readAllBytes(first.get().apk.toPath())));
    }

    private static boolean waitsForDownloadMonitor(Thread waiting) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            if (!waiting.isAlive()) return false;
            if (waiting.getState() == Thread.State.BLOCKED) {
                StackTraceElement[] stack = waiting.getStackTrace();
                // download has exactly one monitor entrance. Inspect the top frame,
                // not an arbitrary frame further down a possibly unrelated monitor wait.
                if (stack.length > 0
                        && stack[0].getClassName().equals(GitHubUpdateRepository.class.getName())
                        && stack[0].getMethodName().equals("download")
                        && waiting.getState() == Thread.State.BLOCKED) return true;
            }
            Thread.yield();
        } while (System.nanoTime() < deadline);
        return false;
    }

    @Test public void matchingLegacyDownloadAdoptsAndBindsCompleteIdentity()
            throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();
        File legacy = new File(temporary.getRoot(), "update-9.apk");
        Files.write(legacy.toPath(), apk);

        VerifiedUpdate first = repository.download(info, ignored -> { });
        assertFalse("a new installer request must use a bound path", legacy.equals(first.apk));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(first.apk.toPath())));
        GitHubUpdateRepository recreated = repository(http, new FakePackages(2, 9, PACKAGE, SIGNER));
        assertEquals(first.apk, recreated.download(info, ignored -> { }).apk);
        assertEquals(first.apk, recreated.revalidate(info, legacy).apk);
        assertEquals(2, temporary.getRoot().listFiles().length);

        UpdateInfo differentUri = UpdateInfo.from(info.metadata(), "https://github.com/other-app");
        assertDownloadFails(recreated, differentUri, UpdateFailure.Kind.INVALID_RELEASE);
        assertRevalidationFails(recreated, differentUri, legacy, UpdateFailure.Kind.INVALID_RELEASE);
        UpdateInfo differentCommit = UpdateInfo.from(ReleaseMetadata.create(9, "0.2.1",
                PACKAGE, "AutoSecretary.apk", apk.length, sha256(apk), SIGNER,
                repeat('d', 40)), APK_URL);
        assertDownloadFails(recreated, differentCommit, UpdateFailure.Kind.INVALID_RELEASE);
        assertRevalidationFails(recreated, differentCommit, legacy, UpdateFailure.Kind.INVALID_RELEASE);

        // A bad bound path is never repaired in place. The matching legacy bytes
        // can be adopted again under the same already-bound contract without HTTP.
        byte[] damaged = "forged".getBytes(StandardCharsets.UTF_8);
        Files.write(first.apk.toPath(), damaged);
        VerifiedUpdate recovered = recreated.download(info, ignored -> { });
        assertFalse(first.apk.equals(recovered.apk));
        assertFalse(legacy.equals(recovered.apk));
        assertEquals(sha256(damaged), sha256(Files.readAllBytes(first.apk.toPath())));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(recovered.apk.toPath())));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(legacy.toPath())));
        assertEquals(recovered.apk, recreated.revalidate(info, legacy).apk);
        assertEquals(3, temporary.getRoot().listFiles().length);
        assertEquals(0, http.downloads.get());
    }

    @Test public void mismatchingUnboundLegacyFailsWithoutReplacingOrDownloading()
            throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        byte[] damaged = "forged".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();
        File legacy = new File(temporary.getRoot(), "update-9.apk");
        Files.write(legacy.toPath(), damaged);

        assertDownloadFails(repository, info, UpdateFailure.Kind.CHECKSUM_MISMATCH);
        assertRevalidationFails(repository, info, legacy, UpdateFailure.Kind.CHECKSUM_MISMATCH);
        assertEquals(sha256(damaged), sha256(Files.readAllBytes(legacy.toPath())));
        assertEquals(1, temporary.getRoot().listFiles().length);
        assertEquals(0, http.downloads.get());
    }

    @Test public void offlineRestoreReclaimsInterruptedAdoptionBeforeCheckingSpace()
            throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        FakePackages packages = new FakePackages(2, 9, PACKAGE, SIGNER);
        GitHubUpdateRepository original = repository(feed(9, apk, PACKAGE, SIGNER, COMMIT), packages);
        UpdateInfo info = original.check().availableUpdate();
        File legacy = new File(temporary.getRoot(), "update-9.apk");
        Files.write(legacy.toPath(), apk);

        // Recreate the disk state just before the atomic move, using the real bound name.
        File bound = original.revalidate(info, legacy).apk;
        File partial = new File(temporary.getRoot(), bound.getName().replace(".apk", ".partial"));
        Files.move(bound.toPath(), partial.toPath());
        File foreign = new File(temporary.getRoot(), "foreign.partial");
        Files.write(foreign.toPath(), apk);
        FakeHttp offline = new FakeHttp();
        GitHubUpdateRepository restarted = new GitHubUpdateRepository(PACKAGE, "ThonkTank",
                "AI-Secretary", "release-metadata.json", "AutoSecretary.apk", "forest-android-",
                temporary.getRoot(), offline, packages, UpdateTrustPolicy.github(),
                () -> partial.exists() ? 0L : apk.length);

        assertEquals(bound, restarted.revalidate(info, legacy).apk);
        assertFalse(partial.exists());
        assertEquals(sha256(apk), sha256(Files.readAllBytes(bound.toPath())));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(legacy.toPath())));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(foreign.toPath())));
        assertEquals(0, offline.downloads.get());
    }

    @Test public void legacyAdoptionRequiresSpaceAndKeepsOldInstallerPath()
            throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        File legacy = new File(temporary.getRoot(), "update-9.apk");
        Files.write(legacy.toPath(), apk);
        GitHubUpdateRepository repository = new GitHubUpdateRepository(PACKAGE, "ThonkTank",
                "AI-Secretary", "release-metadata.json", "AutoSecretary.apk", "forest-android-",
                temporary.getRoot(), http, new FakePackages(2, 9, PACKAGE, SIGNER),
                UpdateTrustPolicy.github(), () -> 1L);
        UpdateInfo info = repository.check().availableUpdate();

        assertDownloadFails(repository, info, UpdateFailure.Kind.STORAGE);
        assertRevalidationFails(repository, info, legacy, UpdateFailure.Kind.STORAGE);
        assertEquals(sha256(apk), sha256(Files.readAllBytes(legacy.toPath())));
        assertEquals(1, temporary.getRoot().listFiles().length);
        assertEquals(0, http.downloads.get());
    }

    @Test public void damagedBoundCandidateCanRedownloadDespiteMismatchingLegacy()
            throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        byte[] damaged = "forged".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();
        VerifiedUpdate first = repository.download(info, ignored -> { });
        File legacy = new File(temporary.getRoot(), "update-9.apk");
        Files.write(legacy.toPath(), damaged);
        Files.write(first.apk.toPath(), damaged);

        VerifiedUpdate recovered = repository.download(info, ignored -> { });
        assertFalse(first.apk.equals(recovered.apk));
        assertFalse(legacy.equals(recovered.apk));
        assertEquals(sha256(damaged), sha256(Files.readAllBytes(first.apk.toPath())));
        assertEquals(sha256(damaged), sha256(Files.readAllBytes(legacy.toPath())));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(recovered.apk.toPath())));
        assertEquals(2, http.downloads.get());
        assertEquals(recovered.apk, repository.revalidate(info, recovered.apk).apk);
        assertRevalidationFails(repository, info, legacy, UpdateFailure.Kind.CHECKSUM_MISMATCH);
    }

    private static void assertDownloadFails(GitHubUpdateRepository repository,
                                            UpdateInfo info, UpdateFailure.Kind kind)
            throws Exception {
        try {
            repository.download(info, ignored -> { });
            fail("unverified download must not reach installer");
        } catch (UpdateFailure error) {
            assertEquals(kind, error.kind());
        }
    }

    @Test public void revalidationChecksPrivatePathAndExactBytesIncludingLegacyFile()
            throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        GitHubUpdateRepository repository = repository(http,
                new FakePackages(2, 9, PACKAGE, SIGNER));
        UpdateInfo info = repository.check().availableUpdate();
        File legacy = new File(temporary.getRoot(), "update-9.apk");
        Files.write(legacy.toPath(), apk);
        FakeHttp offline = new FakeHttp();
        GitHubUpdateRepository restored = repository(offline, new FakePackages(2, 9, PACKAGE, SIGNER));
        VerifiedUpdate adopted = restored.revalidate(info, legacy);
        assertFalse("restored installer request must use a bound path", legacy.equals(adopted.apk));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(adopted.apk.toPath())));
        assertEquals(sha256(apk), sha256(Files.readAllBytes(legacy.toPath())));
        assertEquals(adopted.apk, restored.revalidate(info, legacy).apk);
        assertEquals(2, temporary.getRoot().listFiles().length);
        assertEquals(0, offline.downloads.get());
        File foreign = new File(temporary.getRoot(), "foreign.apk");
        Files.write(foreign.toPath(), apk);
        assertRevalidationFails(repository, info, foreign, UpdateFailure.Kind.STORAGE);
        Files.write(legacy.toPath(), "forged".getBytes(StandardCharsets.UTF_8));
        assertRevalidationFails(repository, info, legacy, UpdateFailure.Kind.CHECKSUM_MISMATCH);
        assertTrue(legacy.delete());
        assertRevalidationFails(repository, info, legacy, UpdateFailure.Kind.STORAGE);
        VerifiedUpdate downloaded = repository.download(info, ignored -> { });
        assertEquals(adopted.apk, downloaded.apk);
        assertEquals(0, http.downloads.get());
        assertEquals(downloaded.apk, repository.revalidate(info, downloaded.apk).apk);
        assertRevalidationFails(repository, UpdateInfo.from(ReleaseMetadata.create(9, "changed",
                PACKAGE, "AutoSecretary.apk", apk.length, sha256(apk), SIGNER, COMMIT), APK_URL),
                downloaded.apk, UpdateFailure.Kind.INVALID_RELEASE);
        GitHubUpdateRepository wrongSigner = repository(http,
                new FakePackages(2, 9, PACKAGE, repeat('c', 64)));
        assertRevalidationFails(wrongSigner, info, downloaded.apk,
                UpdateFailure.Kind.SIGNATURE_MISMATCH);
    }

    private static void assertRevalidationFails(GitHubUpdateRepository repository,
                                                UpdateInfo info, File path,
                                                UpdateFailure.Kind kind) throws Exception {
        try {
            repository.revalidate(info, path);
            fail("unverified restore must not reach installer");
        } catch (UpdateFailure error) {
            assertEquals(kind, error.kind());
        }
    }

    @Test public void insufficientSpaceKeepsCurrentAndUnknownFilesButRemovesObsolete()
            throws Exception {
        byte[] apk = "signed".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, apk, PACKAGE, SIGNER, COMMIT);
        File obsolete = new File(temporary.getRoot(), "update-2.apk");
        File oldPartial = new File(temporary.getRoot(), "update-8.partial");
        File valid = new File(temporary.getRoot(), "update-8.apk");
        File unknown = new File(temporary.getRoot(), "foreign.apk");
        for (File file : new File[]{obsolete, oldPartial, valid, unknown})
            Files.write(file.toPath(), apk);
        GitHubUpdateRepository repository = new GitHubUpdateRepository(PACKAGE, "ThonkTank",
                "AI-Secretary", "release-metadata.json", "AutoSecretary.apk", "forest-android-",
                temporary.getRoot(), http, new FakePackages(2, 9, PACKAGE, SIGNER),
                UpdateTrustPolicy.github(), () -> 1L);
        try {
            repository.download(repository.check().availableUpdate(), ignored -> { });
            fail("insufficient space must not start HTTP");
        } catch (UpdateFailure error) {
            assertEquals(UpdateFailure.Kind.STORAGE, error.kind());
        }
        assertEquals(0, http.downloads.get());
        assertFalse(obsolete.exists());
        assertFalse(oldPartial.exists());
        assertTrue(valid.isFile());
        assertTrue(unknown.isFile());
    }

    @Test public void newerCandidateAndWriteFailureNeverInvalidateEarlierInstallerPath()
            throws Exception {
        byte[] firstBytes = "first".getBytes(StandardCharsets.UTF_8);
        byte[] nextBytes = "other".getBytes(StandardCharsets.UTF_8);
        FakeHttp http = feed(9, firstBytes, PACKAGE, SIGNER, COMMIT);
        AtomicInteger archiveVersion = new AtomicInteger(9);
        PackageEvidenceReader packages = new PackageEvidenceReader() {
            @Override public PackageEvidence installed() throws UpdateFailure {
                return PackageEvidence.of(PACKAGE, 2, Collections.singleton(SIGNER));
            }
            @Override public PackageEvidence archive(File apk) throws UpdateFailure {
                return PackageEvidence.of(PACKAGE, archiveVersion.get(), Collections.singleton(SIGNER));
            }
        };
        GitHubUpdateRepository repository = repository(http, packages);
        VerifiedUpdate first = repository.download(repository.check().availableUpdate(), ignored -> { });
        // This is the path already handed to the Android installer, not an active UI request.
        archiveVersion.set(10);
        http.download = nextBytes;
        UpdateInfo second = UpdateInfo.from(ReleaseMetadata.create(10, "0.2.2",
                PACKAGE, "AutoSecretary.apk", nextBytes.length, sha256(nextBytes),
                SIGNER, COMMIT), APK_URL);
        VerifiedUpdate newer = repository.download(second, ignored -> { });
        assertFalse(first.apk.equals(newer.apk));
        assertEquals(sha256(firstBytes), sha256(Files.readAllBytes(first.apk.toPath())));
        assertEquals(sha256(nextBytes), sha256(Files.readAllBytes(newer.apk.toPath())));

        http.downloadFailure = new UpdateFailure(UpdateFailure.Kind.STORAGE, "write failed");
        UpdateInfo third = UpdateInfo.from(ReleaseMetadata.create(11, "0.2.3",
                PACKAGE, "AutoSecretary.apk", nextBytes.length, sha256(nextBytes),
                SIGNER, COMMIT), APK_URL);
        try {
            repository.download(third, ignored -> { });
            fail("write failure must be returned");
        } catch (UpdateFailure error) {
            assertEquals(UpdateFailure.Kind.STORAGE, error.kind());
        }
        assertEquals(sha256(firstBytes), sha256(Files.readAllBytes(first.apk.toPath())));
        assertEquals(sha256(nextBytes), sha256(Files.readAllBytes(newer.apk.toPath())));
        assertEquals(2, temporary.getRoot().listFiles().length);
    }

    @Test public void metadataParserRejectsUnknownSchemaAndOversizedContracts()
            throws Exception {
        String valid = metadata(3, new byte[]{1}, PACKAGE, SIGNER, COMMIT);
        assertEquals(3, new ReleaseMetadataJsonParser().parse(valid).versionCode);
        assertMetadataRejected(valid.replace("\"schemaVersion\":1", "\"schemaVersion\":2"));
        assertMetadataRejected(valid.replace("\"apkSizeBytes\":1",
                "\"apkSizeBytes\":805306369"));
        assertMetadataRejected(valid.substring(0, valid.length() - 1) + ",\"extra\":true}");
    }

    private void assertRejected(FakeHttp http, UpdateFailure.Kind expected) throws Exception {
        try {
            repository(http, new FakePackages(2, 5, PACKAGE, SIGNER)).check();
            fail("incompatible release must be rejected");
        } catch (UpdateFailure error) {
            assertEquals(expected, error.kind());
        }
    }

    private static void assertMetadataRejected(String value) throws Exception {
        try {
            new ReleaseMetadataJsonParser().parse(value);
            fail("invalid metadata must be rejected");
        } catch (UpdateFailure error) {
            assertEquals(UpdateFailure.Kind.INVALID_RELEASE, error.kind());
        }
    }

    private GitHubUpdateRepository repository(FakeHttp http, PackageEvidenceReader packages) {
        return new GitHubUpdateRepository(PACKAGE, "ThonkTank", "AI-Secretary",
                "release-metadata.json", "AutoSecretary.apk", "forest-android-",
                temporary.getRoot(), http, packages);
    }

    private static FakeHttp feed(long version, byte[] apk, String packageName,
                                 String signer, String metadataCommit) throws Exception {
        FakeHttp http = new FakeHttp();
        String feed = "[{\"tag_name\":\"forest-android-" + version
                + "\",\"draft\":false,\"prerelease\":false,\"target_commitish\":\""
                + COMMIT + "\",\"assets\":[{\"name\":\"release-metadata.json\","
                + "\"browser_download_url\":\"" + METADATA_URL + "\"},{\"name\":"
                + "\"AutoSecretary.apk\",\"browser_download_url\":\"" + APK_URL + "\"}]}]";
        http.responses.put(FEED, feed.getBytes(StandardCharsets.UTF_8));
        http.responses.put(METADATA_URL, metadata(version, apk, packageName, signer,
                metadataCommit).getBytes(StandardCharsets.UTF_8));
        http.download = apk;
        return http;
    }

    private static String metadata(long version, byte[] apk, String packageName,
                                   String signer, String commit) throws Exception {
        return "{\"schemaVersion\":1,\"versionCode\":" + version
                + ",\"versionName\":\"0.2.1\",\"packageName\":\"" + packageName
                + "\",\"apkAsset\":\"AutoSecretary.apk\",\"apkSizeBytes\":" + apk.length
                + ",\"sha256\":\"" + sha256(apk) + "\",\"signerSha256\":\""
                + signer + "\",\"commitSha\":\"" + commit + "\"}";
    }

    private static String sha256(byte[] value) throws Exception {
        StringBuilder result = new StringBuilder();
        for (byte item : MessageDigest.getInstance("SHA-256").digest(value))
            result.append(String.format(Locale.ROOT, "%02x", item & 0xff));
        return result.toString();
    }

    private static String repeat(char value, int count) {
        return String.join("", Collections.nCopies(count, String.valueOf(value)));
    }

    private static final class FakeHttp implements HttpTransport {
        final Map<String, byte[]> responses = new HashMap<>();
        byte[] download;
        UpdateFailure downloadFailure;
        boolean requestedMetadata;
        final AtomicInteger downloads = new AtomicInteger();

        @Override public byte[] get(String url, int maxBytes) {
            if (METADATA_URL.equals(url)) requestedMetadata = true;
            byte[] value = responses.get(url);
            if (value == null) throw new AssertionError("Unexpected URL " + url);
            return value;
        }

        @Override public void download(String url, File destination, long expectedBytes,
                                       long maxBytes, IntConsumer progress) throws UpdateFailure {
            downloads.incrementAndGet();
            assertEquals(APK_URL, url);
            try {
                Files.write(destination.toPath(), download);
            } catch (IOException error) {
                throw new UpdateFailure(UpdateFailure.Kind.STORAGE,
                        "Could not write fake download", error);
            }
            if (downloadFailure != null) throw downloadFailure;
            progress.accept(99);
        }
    }

    private static final class FakePackages implements PackageEvidenceReader {
        private final PackageEvidence installed;
        private final PackageEvidence archive;

        FakePackages(long installedVersion, long archiveVersion, String archivePackage,
                     String signer) throws UpdateFailure {
            Set<String> signers = Collections.singleton(signer);
            installed = PackageEvidence.of(PACKAGE, installedVersion,
                    Collections.singleton(SIGNER));
            archive = PackageEvidence.of(archivePackage, archiveVersion, signers);
        }

        @Override public PackageEvidence installed() { return installed; }
        @Override public PackageEvidence archive(File apk) { return archive; }
    }
}
