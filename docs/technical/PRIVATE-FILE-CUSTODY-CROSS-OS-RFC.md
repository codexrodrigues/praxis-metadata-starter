# RFC (`PLAT-EVO-F`) — Cross-OS Private File Custody Strategy (`PrivateFileCustody`)

- **ID:** `PLAT-EVO-F`
- **Status:** `proposed`
- **Date:** `2026-11-30`
- **Canonical Owner:** `praxis-metadata-starter` (`org.praxisplatform.uischema.io`, `org.praxisplatform.uischema.bulk`)
- **Affected Consumers:** `praxis-metadata-starter` CLIs & test fixtures (`BulkCapacityLocalAdministrationMain`, `BulkCapacityProvisioningMain`, `ResourceContractNeonFixture`, 17 bulk/capacity Postgres/cloud test suites)
- **Outcome Class:** `platform-gap`
- **Change Classification:** `arquitetural` + `transversal` (internal I/O security helper & test decoupling; zero HTTP/OpenAPI/wire schema change)

---

## 1. Objective

Replace direct POSIX-only NIO assumptions (`Files.getPosixFilePermissions`, `Files.setPosixFilePermissions`, `PosixFilePermissions.asFileAttribute`, raw `FileChannel.open(dir, READ)`, and unguarded `Files.createSymbolicLink` in tests) with a cross-OS, **fail-closed** `PrivateFileCustody` helper supporting both POSIX (`0600`/`0700`) and Windows NTFS ACL (`AclFileAttributeView` restricted exclusively to the file owner), enabling full offline unit and CLI verification on Windows workstations without weakening Unix security guarantees.

---

## 2. Observed Evidence, Affected Jobs & Failure Modes

### 2.1 Affected Jobs & Audited Call Sites

`praxis-metadata-starter` ships operator CLIs and test fixtures that store and verify sensitive database credentials and capacity installation receipts in owner-only private files:
- **Production classes (`src/main/java`):**
  1. `org.praxisplatform.uischema.bulk.BulkCapacityLocalAdministrationMain` (`readConfiguration`): enforces absolute normalized path, rejects ancestor symlinks, checks `PosixFilePermission` `0600` on file and `0700` on parent directory, reads with `FileChannel.open(..., READ, LinkOption.NOFOLLOW_LINKS)`.
  2. `org.praxisplatform.uischema.bulk.BulkCapacityProvisioningMain` (`privatePath`, `createReceipt`, `replaceReceipt`, `writeNew`, `syncDirectory`): enforces `rw-------` / `rwx------`, creates temp receipt with `PosixFilePermissions.asFileAttribute`, replaces atomically (`ATOMIC_MOVE`, `REPLACE_EXISTING`), and calls `FileChannel.open(directory, StandardOpenOption.READ)` + `channel.force(true)` in `syncDirectory`.
- **Test fixtures & suites (`src/test/java`):**
  - `ResourceContractNeonFixture` (`recordSecret`, `requirePrivate`, `journal`): currently checks only the target file's permissions (omitting parent-directory permission verification), whereas the two production CLIs enforce custody on both the target file and its parent directory — `PrivateFileCustody` unifies this consistently.
  - The 3 offline unit suites that fail on Windows NTFS during `mvn -Prelease-unit test`:
    - `BulkCapacityLocalAdministrationMainTest`
    - `BulkCapacityProvisioningMainTest`
    - `ResourceContractNeonFixtureTest`
  - 17 additional bulk/capacity integration fixtures & tests under `org.praxisplatform.uischema.bulk` and `org.praxisplatform.uischema.consumer`.

### 2.2 Exact Root Causes on Windows NTFS

1. **`PosixFileAttributeView` throws `UnsupportedOperationException`:**
   - Windows `FileStore.supportsFileAttributeView(PosixFileAttributeView.class)` is `false`. Calls to `Files.getPosixFilePermissions`, `Files.setPosixFilePermissions`, or `PosixFilePermissions.asFileAttribute` fail unconditionally. NTFS instead provides `AclFileAttributeView` and `FileOwnerAttributeView`.
2. **`FileChannel.open(directory, StandardOpenOption.READ)` throws `AccessDeniedException`:**
   - On Unix, opening a directory read-only enables `fsync(dir_fd)` to persist directory entries. On Windows, `CreateFileW` without `FILE_FLAG_BACKUP_SEMANTICS` denies opening directories via `FileChannel`, throwing `AccessDeniedException` in `BulkCapacityProvisioningMain.syncDirectory`.
3. **`Files.createSymbolicLink` requires elevated privileges (`FileSystemException`):**
   - On Windows hosts without Developer Mode or `SeCreateSymbolicLinkPrivilege`, unit tests creating symlinks directly on disk throw `FileSystemException: A required privilege is not held by the client` before even invoking the custody logic under test.
4. **NTFS Reparse Points / Junctions Bypass `Files.isSymbolicLink`:**
   - On Windows NTFS, directory junctions are reparse points where `Files.isSymbolicLink` may return `false`, whereas `BasicFileAttributes.isOther()` (read with `LinkOption.NOFOLLOW_LINKS`) returns `true`.

### 2.3 Current Workaround & Its Cost

Windows contributors currently have to exclude those 3 offline unit suites manually or defer `-Prelease-unit` validation to remote Linux CI, slowing feedback loops and risking regression drift in CLI credential custody logic.

---

## 3. Native Platform Inventory & Adherence Matrix

| Capability | Current Source | Adherence |
|---|---|---|
| Path canonicalization & `NOFOLLOW_LINKS` reads | `BulkCapacityLocalAdministrationMain`, `BulkCapacityProvisioningMain`, `ResourceContractNeonFixture` | `supported-partially` |
| POSIX `0600`/`0700` file/directory custody & `fsync` | Hardcoded in the 2 CLI classes & 1 fixture + 20 test classes | `supported-partially` (Unix-only) |
| Cross-OS `AclFileAttributeView` owner-only custody & unsupported-FS fail-closed check | No shared helper exists in `praxis-metadata-starter` | `platform-gap` |
| OS-decoupled logical CLI tests | Tests call `Files.setPosixFilePermissions` & `Files.createSymbolicLink` directly | `platform-gap` |

---

## 4. Evaluated Alternatives & Rejected Options

| Option | Description | Decision & Rationale |
|---|---|---|
| **Option 1 (Rejected)** | Skip permission checks when `os.name` starts with `"Windows"` or ignore `UnsupportedOperationException`. | **Rejected.** Violates Praxis **fail-closed** security posture: world-readable credential files on shared Windows or FAT32/exFAT drives would silently pass validation! |
| **Option 2 (Rejected)** | Skip POSIX tests via `@DisabledOnOs(OS.WINDOWS)` without implementing Windows ACL custody. | **Rejected.** Leaves `BulkCapacityLocalAdministrationMain` and `BulkCapacityProvisioningMain` broken for real Windows operators and leaves production ACL custody unspecified. |
| **Option 3 (Accepted)** | Introduce `PrivateFileCustody` selecting strategy by **`FileStore.supportsFileAttributeView(...)`** capability (`PosixPrivateFileCustodyStrategy` vs `WindowsAclPrivateFileCustodyStrategy`, fail-closed on unsupported filesystems), plus package-private strategy injection for OS-independent logical CLI tests. | **Accepted.** Preserves strict owner-only custody on both POSIX and Windows NTFS, refuses insecure filesystems (`FAT32`/`exFAT`), and enables deterministic cross-OS unit testing. |

---

## 5. Proposed Canonical Architecture & Contracts

### 5.1 Capability-Based Strategy Selection (No `os.name` Guesswork)

Create `org.praxisplatform.uischema.io.PrivateFileCustody` (or `org.praxisplatform.uischema.bulk.PrivateFileCustody`, exposed cleanly inside `praxis-metadata-starter`):

```java
public final class PrivateFileCustody {

    public interface CustodyStrategy {
        void requirePrivateFile(Path file) throws IOException;
        void requirePrivateDirectory(Path directory) throws IOException;
        Path createPrivateDirectory(Path directory) throws IOException;
        Path createPrivateFile(Path file) throws IOException;
        Path createPrivateTempFile(Path directory, String prefix, String suffix) throws IOException;
        void enforcePrivateFile(Path file) throws IOException;
        void enforcePrivateDirectory(Path directory) throws IOException;
        void writeNewPrivate(Path file, byte[] content) throws IOException;
        void replacePrivateAtomically(Path targetFile, byte[] content) throws IOException;
        void syncDirectoryIfSupported(Path directory) throws IOException;
    }
```

#### Strategy Selection Algorithm (`resolveStrategy(Path path)`)
Walk to the nearest existing ancestor `probe` to obtain `FileStore store = Files.getFileStore(probe)`:
1. If `store.supportsFileAttributeView(PosixFileAttributeView.class)` -> **`PosixPrivateFileCustodyStrategy`**.
2. Else if `store.supportsFileAttributeView(AclFileAttributeView.class)` and `store.supportsFileAttributeView(FileOwnerAttributeView.class)` -> **`WindowsAclPrivateFileCustodyStrategy`**.
3. Else -> **Fail Closed**: throw `UnsupportedOperationException("Filesystem store '" + store.type() + "' supports neither POSIX permissions nor NTFS ACLs for private file custody.")`.

*(Choosing by `FileStore` capability instead of `System.getProperty("os.name")` handles mixed mounts such as Windows SMB/WSL2/FAT32 USB drives or POSIX filesystems correctly.)*

### 5.2 Shared Fail-Closed Path & Link Verification (Both Strategies)

Before reading, writing, or checking ACLs/modes on `path`:
1. Require `path != null && path.isAbsolute() && path.normalize().equals(path)`.
2. **Custody-Root-Bounded Ancestor Link Check:**
   - OS temporary roots frequently traverse platform-managed canonical links above any custody workspace (for example, macOS `/var -> /private/var` or Windows profile/temp junctions). Walking blindly to filesystem root `/` fails spuriously unless base directories are canonicalized first!
   - Therefore, callers provide (or `PrivateFileCustody` resolves) a canonicalized `custodyRoot = baseDir.toRealPath()` (rejecting if a symlink/junction exists at or below `custodyRoot`, while validating CLI operator-supplied literal paths end-to-end when no separate root is declared), walking every existing component inside the custody boundary:
     - Reject if `Files.isSymbolicLink(component)`.
     - Read `BasicFileAttributes attrs = Files.readAttributes(component, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS)` and reject if `attrs.isOther()` (blocks NTFS junctions, reparse points, FIFO/device nodes).
3. Verify `Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)` (for files) or `Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)` (for directories).
4. Enforce `readPrivateBytes(Path file, int maxBytes)` using `FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)` and verifying size `<= maxBytes`.
5. Note on `ResourceContractNeonFixture` parity: migrating `ResourceContractNeonFixture` onto `PrivateFileCustody` brings parent-directory custody verification into line with `BulkCapacityLocalAdministrationMain` and `BulkCapacityProvisioningMain`.

### 5.3 Strategy Implementations

#### A. `PosixPrivateFileCustodyStrategy` (Unix / Linux / macOS)
- `requirePrivateFile`: `Files.getPosixFilePermissions(file, LinkOption.NOFOLLOW_LINKS)` must equal `{OWNER_READ, OWNER_WRITE}` (`0600`).
- `requirePrivateDirectory`: `Files.getPosixFilePermissions(dir, LinkOption.NOFOLLOW_LINKS)` must equal `{OWNER_READ, OWNER_WRITE, OWNER_EXECUTE}` (`0700`).
- `createPrivateFile` / `createPrivateTempFile` / `writeNewPrivate`: creates atomically with `PosixFilePermissions.asFileAttribute(...)` (`CREATE_NEW` + `NOFOLLOW_LINKS`), never creating a temporary file with inherited broad permissions first!
- `syncDirectoryIfSupported`: `try (FileChannel ch = FileChannel.open(dir, StandardOpenOption.READ)) { ch.force(true); }`.

#### B. `WindowsAclPrivateFileCustodyStrategy` (Windows NTFS — Least-Privilege Owner ACLs)
- **Explicit Least-Privilege Permission Sets (Never `allOf` on Secret Files!):**
  - `OWNER_FILE_PERMISSIONS` (POSIX `0600` equivalent — explicitly **excludes** `EXECUTE` and `DELETE_CHILD`):
    `READ_DATA`, `WRITE_DATA`, `APPEND_DATA`, `READ_NAMED_ATTRS`, `WRITE_NAMED_ATTRS`, `READ_ATTRIBUTES`, `WRITE_ATTRIBUTES`, `DELETE`, `READ_ACL`, `WRITE_ACL`, `SYNCHRONIZE`.
  - `OWNER_DIR_PERMISSIONS` (POSIX `0700` equivalent):
    `LIST_DIRECTORY` (`READ_DATA`), `ADD_FILE` (`WRITE_DATA`), `ADD_SUBDIRECTORY` (`APPEND_DATA`), `DELETE_CHILD`, `READ_NAMED_ATTRS`, `WRITE_NAMED_ATTRS`, `READ_ATTRIBUTES`, `WRITE_ATTRIBUTES`, `DELETE`, `READ_ACL`, `WRITE_ACL`, `SYNCHRONIZE`, `EXECUTE`.
- **Canonical Owner-Only ACL Construction (Non-Inheritable + Post-Create Verification):**
  1. Resolve owner via `UserPrincipal owner = Files.getOwner(existingOrParentDir, LinkOption.NOFOLLOW_LINKS)` (or current process owner when creating).
  2. Build a single `AclEntry` (`AclEntryType.ALLOW`, `principal = owner`, `permissions = OWNER_FILE_PERMISSIONS` for files or `OWNER_DIR_PERMISSIONS` for directories) with **empty inheritance flags** (`flags = Set.of()`, no `FILE_INHERIT`/`DIRECTORY_INHERIT` leaking inherited ACLs).
  3. Pass `FileAttribute<List<AclEntry>>` (`name() == "acl:acl"`) directly to `Files.createFile`, `Files.createTempFile`, `Files.createDirectory`, and `FileChannel.open(..., CREATE_NEW, NOFOLLOW_LINKS)` so files are **born private** with zero race window, then immediately execute `AclFileAttributeView.setAcl(List.of(ownerEntry))` (stripping any platform-injected inherited ACEs if the parent directory had inheritance enabled) and run post-write `requirePrivateFile` / `requirePrivateDirectory` verification!
- **Strict ACL Verification (`requirePrivateFile` / `requirePrivateDirectory`):**
  1. Read `AclFileAttributeView aclView = Files.getFileAttributeView(path, AclFileAttributeView.class, LinkOption.NOFOLLOW_LINKS)` and `UserPrincipal owner = aclView.getOwner()`.
  2. Fail closed if `aclView == null || owner == null`.
  3. Read `List<AclEntry> entries = aclView.getAcl()`. Fail closed if `entries.isEmpty()`.
  4. **Exact Owner-Privilege & Zero Non-Owner Grant Invariants:**
     - Reject any `AclEntry` whose `type() != AclEntryType.ALLOW` (fail closed on explicit `DENY` ACEs or unexpected audit entries distorting effective access) or whose `!entry.principal().equals(owner)` — rejecting `Everyone`, `BUILTIN\Users`, `Authenticated Users`, `NT AUTHORITY\SYSTEM`, `BUILTIN\Administrators` (unless `owner` itself is that exact principal), or any secondary user!
     - On regular files (`requirePrivateFile`): reject if the owner ACE grants `EXECUTE` or omits core `READ_DATA` / `WRITE_DATA` permissions (rejecting over-permissive executable secret files and broken read-only/empty ACLs), and reject unexpected inheritance flags (`FILE_INHERIT` / `DIRECTORY_INHERIT`).
     - On directories (`requirePrivateDirectory`): require `LIST_DIRECTORY`, `ADD_FILE`, `EXECUTE` for owner and zero non-owner `ALLOW` entries.
- **Directory Sync (`syncDirectoryIfSupported`):**
  1. Re-verify `requirePrivateDirectory(directory)` (checking no symlinks/junctions and strict owner-only ACL).
  2. Do **not** invoke `FileChannel.open(directory, READ)` on NTFS (since NTFS lacks backup-semantics directory opening in JDK NIO and guarantees metadata atomicity via `$LogFile` + `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` after `fileChannel.force(true)` on the closed temp file).

### 5.4 Refactoring Plan for Production & Test Call Sites

1. **Production classes (`BulkCapacityLocalAdministrationMain`, `BulkCapacityProvisioningMain`):**
   - Delegate all path/permission checks, receipt creation/atomic replacement, temp files, and directory sync to `PrivateFileCustody`.
   - Expose package-private overload taking `PrivateFileCustody` (for deterministic testing without mutating production default `PrivateFileCustody.systemDefault()`).
2. **Test Fixtures & Suites (`ResourceContractNeonFixture` + 17 test helpers):**
   - Replace direct `Files.setPosixFilePermissions` / `Files.getPosixFilePermissions` / `PosixFilePermissions.asFileAttribute` with `PrivateFileCustody` (`createPrivateFile`, `enforcePrivateFile`, `requirePrivateFile`, `enforcePrivateDirectory`).
3. **Decoupling Logical Tests from OS Privileges:**
   - Split tests into two clean layers:
     - **OS-independent logical CLI tests** (`BulkCapacityLocalAdministrationMainTest`, `BulkCapacityProvisioningMainTest`): test JSON parsing, URL validation, atomic receipt replacement logic, and rejection of insecure permissions/symlinks using `PrivateFileCustody` (with a deterministic fake/in-memory `CustodyStrategy` for symlink/insecure-permission branches where OS privilege might be absent on unprivileged Windows!).
     - **Real OS Custody Integration Tests:**
       - `PosixPrivateFileCustodyStrategyTest` (`@EnabledIf` POSIX `FileStore` support): verifies real `0600`/`0700` rejection, `chmod 0644` rejection, symlink rejection, and directory `fsync`.
       - `WindowsAclPrivateFileCustodyStrategyTest` (`@EnabledIf` `AclFileAttributeView` & `!PosixFileAttributeView`): verifies real NTFS owner-only ACL creation, rejection of `BUILTIN\Users` / `Everyone` `ALLOW` entries, junction/reparse-point rejection via `BasicFileAttributes.isOther()`, and atomic receipt replacement without `AccessDeniedException`.
       - Any test invoking real `Files.createSymbolicLink` wraps link creation in `Assumptions.assumeTrue(...)` **only** when OS throws privilege-missing `FileSystemException`, never swallowing permission failures on `PrivateFileCustody` itself.

---

## 6. Public Contract Impact & Backward Compatibility Checklist

| Surface | Impact | Compatibility Strategy |
|---|---|---|
| HTTP / OpenAPI / `x-ui` / `@UISchema` / DB | None. | Zero impact on API/UI consumers. |
| CLI Exit Codes & JSON Output (`BulkCapacityLocalAdministrationMain`, `BulkCapacityProvisioningMain`) | Unchanged (`64` + `INVALID_INPUT` on bad path/permissions; `0` + `OK` on valid custody). | 100% compatible CLI operator contract across Linux, macOS, and Windows. |
| `PrivateFileCustody` Java API | New internal/utility class in `praxis-metadata-starter`. | Additive; keeps existing Unix `0600`/`0700` behavior bit-for-bit identical on POSIX systems. |

---

## 7. Phased Adoption, Migration & Workaround Removal Plan

1. **Phase 1 — Helper & Unit Coverage (`praxis-metadata-starter`):**
   - Implement `PrivateFileCustody`, `PosixPrivateFileCustodyStrategy`, and `WindowsAclPrivateFileCustodyStrategy` plus dedicated strategy tests for both Unix and Windows NTFS.
2. **Phase 2 — Production CLI & Fixture Adoption:**
   - Migrate `BulkCapacityLocalAdministrationMain`, `BulkCapacityProvisioningMain`, and `ResourceContractNeonFixture`, plus `BulkCapacityLocalAdministrationMainTest`, `BulkCapacityProvisioningMainTest`, and `ResourceContractNeonFixtureTest`.
3. **Phase 3 — Remaining Test Helpers:**
   - Migrate the remaining 17 bulk integration test helpers so the full test suite passes cleanly on both Linux CI and Windows developer stations.

---

## 8. Neutral Acceptance Criteria & Focused Verification

1. **Windows Workstation Validation (`mvn -Prelease-unit test`):**
   - `BulkCapacityLocalAdministrationMainTest`, `BulkCapacityProvisioningMainTest`, `ResourceContractNeonFixtureTest`, and `WindowsAclPrivateFileCustodyStrategyTest` pass with `0` errors and `0` skipped custody assertions (only optional OS symlink privilege test gated by explicit JUnit assumption if unprivileged).
   - Adding a `BUILTIN\Users` `READ_DATA` `ALLOW` ACE, an inherited non-owner ACE, a `DENY` ACE, or an unexpected `EXECUTE` permission on an NTFS receipt file causes `PrivateFileCustody.requirePrivateFile(...)` to reject fail-closed, while owner-only `OWNER_FILE_PERMISSIONS` (`0600` parity) and `OWNER_DIR_PERMISSIONS` (`0700` parity) inside canonicalized `custodyRoot` succeed cleanly.
   - Attempting custody on an in-memory or non-POSIX/non-ACL `FileStore` throws `UnsupportedOperationException` fail-closed.
2. **Linux / macOS CI Validation:**
   - `PosixPrivateFileCustodyStrategyTest` and existing POSIX integration tests pass identically (`0600`/`0700`, `ATOMIC_MOVE`, `syncDirectory` `fsync`, symlink rejection inside canonicalized custody boundaries including `/var -> /private/var` macOS compatibility).
3. **Success Metric:** `mvn -Prelease-unit test` completes with `0` failures and `0` errors on both Windows NTFS and Linux POSIX without test exclusions.
