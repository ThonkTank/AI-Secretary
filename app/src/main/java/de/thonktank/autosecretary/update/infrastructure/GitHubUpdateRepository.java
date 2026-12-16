package de.thonktank.autosecretary.update.infrastructure;

import android.content.Context;

import de.thonktank.autosecretary.update.application.UpdateRepository;
import de.thonktank.autosecretary.update.application.VerifiedUpdate;
import de.thonktank.autosecretary.update.domain.PackageEvidence;
import de.thonktank.autosecretary.update.domain.ReleaseMetadata;
import de.thonktank.autosecretary.update.domain.UpdateCheckResult;
import de.thonktank.autosecretary.update.domain.UpdateFailure;
import de.thonktank.autosecretary.update.domain.UpdateInfo;
import de.thonktank.autosecretary.update.domain.UpdateRules;
import de.thonktank.autosecretary.update.domain.UpdateTrustPolicy;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GitHubUpdateRepository implements UpdateRepository {
    private static final String OFFLINE_TAG_PREFIX = "forest-offline-";
    private static final int MAX_RELEASE_FEED_BYTES = 1_000_000;
    private static final int MAX_METADATA_BYTES = 16_384;

    private static final Pattern COMPLETE_NAME = Pattern.compile(
            "update-([1-9][0-9]*)(?:-[0-9a-f]{64}-[0-9a-f]{64}(?:-[1-9][0-9]*)?)?\\.apk");
    private static final Pattern PARTIAL_NAME = Pattern.compile(
            "update-([1-9][0-9]*)(?:-[0-9a-f]{64}-[0-9a-f]{64}(?:-[1-9][0-9]*)?)?\\.partial");

    private final Object fileLock = new Object();
    private final LongSupplier usableSpace;
    private final String packageName;
    private final String releasesUrl;
    private final String metadataAsset;
    private final String apkAsset;
    private final String tagPrefix;
    private final File updateDirectory;
    private final HttpTransport http;
    private final UpdateTrustPolicy trust;
    private final PackageEvidenceReader packages;
    private final ReleaseMetadataJsonParser metadataParser = new ReleaseMetadataJsonParser();

    public GitHubUpdateRepository(Context context, String owner, String repository,
                                  String metadataAsset, String apkAsset, String tagPrefix,
                                  HttpTransport http, UpdateTrustPolicy trust) {
        this(context.getPackageName(), owner, repository, metadataAsset, apkAsset, tagPrefix,
                new File(context.getCacheDir(), "updates"), http,
                new AndroidPackageEvidenceReader(context), trust);
    }

    GitHubUpdateRepository(String packageName, String owner, String repository,
                           String metadataAsset, String apkAsset, String tagPrefix,
                           File updateDirectory, HttpTransport http,
                           PackageEvidenceReader packages) {
        this(packageName, owner, repository, metadataAsset, apkAsset, tagPrefix,
                updateDirectory, http, packages, UpdateTrustPolicy.github());
    }

    GitHubUpdateRepository(String packageName, String owner, String repository,
                           String metadataAsset, String apkAsset, String tagPrefix,
                           File updateDirectory, HttpTransport http,
                           PackageEvidenceReader packages, UpdateTrustPolicy trust) {
        this(packageName, owner, repository, metadataAsset, apkAsset, tagPrefix,
                updateDirectory, http, packages, trust, updateDirectory::getUsableSpace);
    }

    GitHubUpdateRepository(String packageName, String owner, String repository,
                           String metadataAsset, String apkAsset, String tagPrefix,
                           File updateDirectory, HttpTransport http,
                           PackageEvidenceReader packages, UpdateTrustPolicy trust,
                           LongSupplier usableSpace) {
        this.usableSpace = usableSpace;
        this.packageName = packageName;
        this.releasesUrl = "https://api.github.com/repos/" + owner + "/" + repository
                + "/releases?per_page=30";
        this.metadataAsset = metadataAsset;
        this.apkAsset = apkAsset;
        this.tagPrefix = tagPrefix;
        this.updateDirectory = updateDirectory;
        this.http = http;
        this.packages = packages;
        this.trust = trust;
    }

    @Override public UpdateCheckResult check() throws UpdateFailure {
        try {
            PackageEvidence installed = packages.installed();
            trust.requireTrusted(releasesUrl);
            JSONArray releases = new JSONArray(new String(http.get(releasesUrl,
                    MAX_RELEASE_FEED_BYTES), StandardCharsets.UTF_8));
            JSONObject candidate = newestCompatibleRelease(releases);
            if (candidate == null) return UpdateCheckResult.current();
            long taggedVersion = taggedVersion(candidate.getString("tag_name"));
            if (taggedVersion <= installed.versionCode) return UpdateCheckResult.current();
            JSONObject assets = assetsByName(candidate.getJSONArray("assets"));
            String metadataUrl = assetUrl(assets, metadataAsset);
            String apkUrl = assetUrl(assets, apkAsset);
            trust.requireTrusted(metadataUrl);
            trust.requireTrusted(apkUrl);
            ReleaseMetadata metadata = metadataParser.parse(new String(
                    http.get(metadataUrl, MAX_METADATA_BYTES), StandardCharsets.UTF_8));
            UpdateRules.requireAvailable(packageName, apkAsset, taggedVersion,
                    candidate.optString("target_commitish", ""), metadata, installed);
            return UpdateCheckResult.available(UpdateInfo.from(metadata, apkUrl));
        } catch (UpdateFailure error) {
            throw error;
        } catch (JSONException error) {
            throw new UpdateFailure(UpdateFailure.Kind.INVALID_RELEASE,
                    "GitHub release feed is malformed", error);
        }
    }

    @Override public VerifiedUpdate download(UpdateInfo update, IntConsumer progress)
            throws UpdateFailure {
        synchronized (fileLock) {
            requireContract(update);
            ensureDirectory();
            PackageEvidence installed = packages.installed();
            requireUpgrade(update, installed);
            cleanObsoleteFiles(installed.versionCode);
            File base = new File(updateDirectory, candidateName(update));
            File legacy = new File(updateDirectory, legacyName(update));
            List<File> candidates = boundCandidates(update, base, legacy);
            VerifiedUpdate result = reusableCandidate(update, installed, candidates);
            if (result == null) {
                CandidateWriter writer = partial -> http.download(update.apkUri().toString(),
                        partial, update.sizeBytes, ReleaseMetadata.MAX_APK_BYTES, progress);
                if (exists(legacy)) {
                    try {
                        verifyBytes(update, legacy, installed);
                        writer = partial -> copyLegacy(legacy, partial);
                    } catch (UpdateFailure error) {
                        // Only an existing binding disambiguates damage from a conflicting release.
                        if (candidates.isEmpty() || error.kind() != UpdateFailure.Kind.CHECKSUM_MISMATCH)
                            throw error;
                    }
                }
                result = publishCandidate(update, base, writer);
            }
            progress.accept(100);
            return result;
        }
    }

    @Override public VerifiedUpdate revalidate(UpdateInfo update, File apk) throws UpdateFailure {
        synchronized (fileLock) {
            requireContract(update);
            PackageEvidence installed = packages.installed();
            requireUpgrade(update, installed);
            File base = new File(updateDirectory, candidateName(update));
            File legacy = new File(updateDirectory, legacyName(update));
            List<File> candidates = boundCandidates(update, base, legacy);
            if (apk == null || !apk.getAbsoluteFile().equals(
                    new File(updateDirectory, apk.getName()).getAbsoluteFile())
                    || (!isBoundCandidate(apk, base) && !apk.getName().equals(legacy.getName())))
                throw storage("Restored update path is not a matching cache candidate", null);
            if (isBoundCandidate(apk, base)) return verifyCandidate(update, apk, installed);

            // Validate the actual restored reference even when a bound copy exists.
            verifyBytes(update, apk, installed);
            VerifiedUpdate reusable = reusableCandidate(update, installed, candidates);
            if (reusable != null) return reusable;
            // A process exit during adoption can leave the destination partial behind.
            cleanObsoleteFiles(installed.versionCode);
            return publishCandidate(update, base, partial -> copyLegacy(apk, partial));
        }
    }

    private VerifiedUpdate reusableCandidate(UpdateInfo update, PackageEvidence installed,
                                             List<File> candidates) throws UpdateFailure {
        for (File candidate : candidates) {
            try {
                return verifyCandidate(update, candidate, installed);
            } catch (UpdateFailure error) {
                // Only proven incorrect bytes permit a new path for the same identity.
                // A previously issued path is never repaired in place.
                if (error.kind() != UpdateFailure.Kind.CHECKSUM_MISMATCH) throw error;
            }
        }
        return null;
    }

    private interface CandidateWriter {
        void write(File partial) throws UpdateFailure;
    }

    private static void copyLegacy(File legacy, File partial) throws UpdateFailure {
        try {
            Files.copy(legacy.toPath(), partial.toPath(), LinkOption.NOFOLLOW_LINKS);
        } catch (IOException error) {
            throw storage("Could not copy legacy update", error);
        }
    }

    private VerifiedUpdate publishCandidate(UpdateInfo update, File base, CandidateWriter writer)
            throws UpdateFailure {
        requireSpace(update.sizeBytes);
        File complete = unusedCandidatePath(base);
        File partial = new File(updateDirectory, complete.getName().replace(".apk", ".partial"));
        if (exists(partial)) throw storage("Update partial path is not available", null);
        try {
            writer.write(partial);
            verifyBytes(update, partial, packages.installed());
            if (exists(complete)) throw storage("Update candidate already exists", null);
            try {
                Files.move(partial.toPath(), complete.toPath(), StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException error) {
                throw storage("Could not atomically finalize update download", error);
            }
            return VerifiedUpdate.fromVerifiedFile(update, complete);
        } finally {
            // A failed new download never deletes a previously handed-off APK.
            deleteBestEffort(partial);
        }
    }

    private void requireContract(UpdateInfo update) throws UpdateFailure {
        if (update == null || !packageName.equals(update.metadata().packageName)
                || !apkAsset.equals(update.metadata().apkAsset))
            throw new UpdateFailure(UpdateFailure.Kind.INVALID_RELEASE,
                    "Update release contract is missing or incompatible");
        trust.requireTrusted(update.apkUri().toString());
    }

    private void requireUpgrade(UpdateInfo update, PackageEvidence installed) throws UpdateFailure {
        if (update.versionCode <= installed.versionCode)
            throw new UpdateFailure(UpdateFailure.Kind.INCOMPATIBLE_RELEASE,
                    "Update is no longer an upgrade");
        if (!installed.signers.contains(update.metadata().signerSha256))
            throw new UpdateFailure(UpdateFailure.Kind.SIGNATURE_MISMATCH,
                    "Release signer is incompatible");
    }

    private void ensureDirectory() throws UpdateFailure {
        if ((!updateDirectory.exists() && !updateDirectory.mkdirs())
                || !updateDirectory.isDirectory()
                || Files.isSymbolicLink(updateDirectory.toPath()))
            throw storage("Could not open private update directory", null);
    }

    private void requireSpace(long bytes) throws UpdateFailure {
        long available;
        try {
            available = usableSpace.getAsLong();
        } catch (RuntimeException error) {
            throw storage("Could not determine usable update space", error);
        }
        if (available < bytes)
            throw storage("Insufficient usable space for update", null);
    }

    private static String legacyName(UpdateInfo update) {
        return "update-" + update.versionCode + ".apk";
    }

    private static String candidateName(UpdateInfo update) {
        MessageDigest digest = newDigest();
        // Hash UTF-16 code units explicitly so even malformed JSON surrogate sequences
        // cannot collapse distinct identity strings into the same encoded input.
        String contract = update.releaseIdentity();
        for (int i = 0; i < contract.length(); i++) {
            char unit = contract.charAt(i);
            digest.update((byte) (unit >>> 8));
            digest.update((byte) unit);
        }
        String identity = hex(digest.digest());
        return "update-" + update.versionCode + "-" + update.metadata().sha256
                + "-" + identity + ".apk";
    }

    private List<File> boundCandidates(UpdateInfo update, File base, File legacy)
            throws UpdateFailure {
        List<File> matching = new ArrayList<>();
        for (File file : cacheFiles()) {
            if (candidateVersion(file, COMPLETE_NAME) != update.versionCode || file.equals(legacy))
                continue;
            if (!isBoundCandidate(file, base))
                throw new UpdateFailure(UpdateFailure.Kind.INVALID_RELEASE,
                        "Conflicting stable update identity already exists");
            matching.add(file);
        }
        return matching;
    }

    private static boolean isBoundCandidate(File file, File base) {
        String name = file.getName();
        String baseName = base.getName();
        return name.equals(baseName) || (name.startsWith(stem(baseName) + "-")
                && COMPLETE_NAME.matcher(name).matches());
    }

    private File unusedCandidatePath(File base) {
        File candidate = base;
        int suffix = 1;
        while (exists(candidate))
            candidate = new File(updateDirectory, stem(base.getName()) + "-" + suffix++ + ".apk");
        return candidate;
    }

    private static String stem(String apkName) {
        return apkName.substring(0, apkName.length() - ".apk".length());
    }

    private VerifiedUpdate verifyCandidate(UpdateInfo update, File apk, PackageEvidence installed)
            throws UpdateFailure {
        verifyBytes(update, apk, installed);
        return VerifiedUpdate.fromVerifiedFile(update, apk);
    }

    private void verifyBytes(UpdateInfo update, File apk, PackageEvidence installed)
            throws UpdateFailure {
        try {
            if (Files.isSymbolicLink(updateDirectory.toPath()) || Files.isSymbolicLink(apk.toPath())
                    || !apk.isFile()
                    || !updateDirectory.getCanonicalFile().equals(
                            apk.getCanonicalFile().getParentFile()))
                throw storage("Update file is unavailable or outside private cache", null);
        } catch (IOException error) {
            throw storage("Could not verify update cache path", error);
        }
        if (apk.length() != update.sizeBytes
                || !sha256(apk).equals(update.metadata().sha256))
            throw new UpdateFailure(UpdateFailure.Kind.CHECKSUM_MISMATCH,
                    "APK length or checksum does not match metadata");
        PackageEvidence archive = packages.archive(apk);
        UpdateRules.requireDownloaded(packageName, update, installed, archive);
    }

    private static boolean exists(File file) {
        return Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    private File[] cacheFiles() throws UpdateFailure {
        File[] files = updateDirectory.listFiles();
        if (files == null) throw storage("Could not inspect update directory", null);
        return files;
    }

    private static long candidateVersion(File file, Pattern pattern) {
        Matcher name = pattern.matcher(file.getName());
        if (!name.matches()) return -1;
        try {
            return Long.parseLong(name.group(1));
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private void cleanObsoleteFiles(long installedVersion) throws UpdateFailure {
        for (File file : cacheFiles()) {
            if (!Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) continue;
            long version = candidateVersion(file, COMPLETE_NAME);
            if (candidateVersion(file, PARTIAL_NAME) > 0
                    || (version > 0 && version <= installedVersion)) {
                if (!file.delete()) throw storage("Could not clear obsolete update file", null);
            }
        }
    }

    private JSONObject newestCompatibleRelease(JSONArray releases)
            throws JSONException, UpdateFailure {
        JSONObject result = null;
        long best = -1;
        for (int index = 0; index < releases.length(); index++) {
            JSONObject release = releases.getJSONObject(index);
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) continue;
            String tag = release.optString("tag_name", "");
            if (!tag.startsWith(tagPrefix) && !tag.startsWith(OFFLINE_TAG_PREFIX)) continue;
            long version = taggedVersion(tag);
            if (version > best) {
                best = version;
                result = release;
            }
        }
        return result;
    }

    private long taggedVersion(String tag) throws UpdateFailure {
        String prefix = tag.startsWith(OFFLINE_TAG_PREFIX) ? OFFLINE_TAG_PREFIX : tagPrefix;
        if (!tag.startsWith(prefix))
            throw new UpdateFailure(UpdateFailure.Kind.INVALID_RELEASE,
                    "Unexpected release tag");
        try {
            long value = Long.parseLong(tag.substring(prefix.length()));
            if (value <= 0) throw new NumberFormatException();
            return value;
        } catch (NumberFormatException error) {
            throw new UpdateFailure(UpdateFailure.Kind.INVALID_RELEASE,
                    "Invalid release version tag", error);
        }
    }

    private static JSONObject assetsByName(JSONArray assets) throws JSONException {
        JSONObject result = new JSONObject();
        for (int index = 0; index < assets.length(); index++) {
            JSONObject asset = assets.getJSONObject(index);
            result.put(asset.getString("name"), asset.getString("browser_download_url"));
        }
        return result;
    }

    private static String assetUrl(JSONObject assets, String name)
            throws JSONException, UpdateFailure {
        String value = assets.optString(name, "");
        if (value.isEmpty() || !value.startsWith("https://"))
            throw new UpdateFailure(UpdateFailure.Kind.INVALID_RELEASE,
                    "Release is missing " + name);
        return value;
    }

    private static String sha256(File file) throws UpdateFailure {
        try {
            MessageDigest digest = newDigest();
            try (FileInputStream input = new FileInputStream(file)) {
                byte[] buffer = new byte[16 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) digest.update(buffer, 0, read);
            }
            return hex(digest.digest());
        } catch (IOException error) {
            throw storage("Could not read downloaded update", error);
        }
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("Android runtime does not provide SHA-256", error);
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(64);
        for (byte item : bytes)
            result.append(String.format(Locale.ROOT, "%02x", item & 0xff));
        return result.toString();
    }

    private static void deleteBestEffort(File file) {
        if (file.exists()) file.delete();
    }

    private static UpdateFailure storage(String message, Throwable cause) {
        return new UpdateFailure(UpdateFailure.Kind.STORAGE, message, cause);
    }
}
