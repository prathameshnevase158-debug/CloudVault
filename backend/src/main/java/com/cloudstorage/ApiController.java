
package com.cloudstorage;

import com.cloudstorage.service.StorageService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.data.domain.*;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api")
public class ApiController {

    final UserRepository users;
    final FolderRepository folders;
    final FileRepository files;
    final VersionRepository versions;
    final ShareRepository shares;
    final LinkShareRepository links;
    final StarRepository stars;
    final ActivityRepository activities;
    final TagRepository tags;
    final ItemTagRepository itemTags;
    final StoragePlanRepository plans;
    final RevokedTokenRepository revoked;
    final PasswordEncoder encoder;
    final JwtService jwt;
    final StorageService storage;

    ApiController(
            UserRepository a,
            FolderRepository b,
            FileRepository c,
            VersionRepository d,
            ShareRepository e,
            LinkShareRepository f,
            StarRepository g,
            ActivityRepository h,
            TagRepository i,
            ItemTagRepository j,
            StoragePlanRepository p,
            RevokedTokenRepository rt,
            PasswordEncoder k,
            JwtService l,
            StorageService m
    ) {
        users = a;
        folders = b;
        files = c;
        versions = d;
        shares = e;
        links = f;
        stars = g;
        activities = h;
        tags = i;
        itemTags = j;
        plans = p;
        revoked = rt;
        encoder = k;
        jwt = l;
        storage = m;
    }

    // AUTHENTICATION

    @PostMapping("/auth/register")
    ResponseEntity<?> register(@Valid @RequestBody Register r) {

        if (users.findByEmailIgnoreCase(r.email()).isPresent()) {
            return ResponseEntity.status(409)
                    .body(Map.of("message", "Email already registered"));
        }

        User u = new User();
        u.email = r.email().toLowerCase();
        u.displayName = r.name();
        u.passwordHash = encoder.encode(r.password());
        u.plan = plans.findByCode("FREE").orElse(null);

        if (u.plan != null) {
            u.quotaBytes = u.plan.quotaBytes;
        }

        users.save(u);
        log(u, "REGISTER", null, null, "Account created");

        return ResponseEntity.status(201).body(auth(u));
    }

    @PostMapping("/auth/login")
    ResponseEntity<?> login(@Valid @RequestBody Login r) {

        User u = users.findByEmailIgnoreCase(r.email())
                .orElseThrow(() ->
                        new ApiException(401, "Invalid email or password"));

        if (u.passwordHash == null ||
                !encoder.matches(r.password(), u.passwordHash)) {
            throw new ApiException(401, "Invalid email or password");
        }

        log(u, "LOGIN", null, null, "Email login");

        return ResponseEntity.ok(auth(u));
    }

    @GetMapping("/auth/me")
    Map<String, Object> me(@AuthenticationPrincipal User u) {
        return user(u);
    }

    @PostMapping("/auth/logout")
    ResponseEntity<Void> logout(
            @AuthenticationPrincipal User u,
            @RequestHeader(value = "Authorization", required = false)
            String auth
    ) {
        if (auth != null && auth.startsWith("Bearer ")) {
            RevokedToken x = new RevokedToken();
            x.tokenHash = hash(auth.substring(7));
            x.expiresAt = Instant.now().plusMillis(86400000);
            revoked.save(x);
        }

        SecurityContextHolder.clearContext();
        log(u, "LOGOUT", null, null, "Logout");

        return ResponseEntity.noContent().build();
    }

    // FOLDERS

    @GetMapping("/folders")
    List<Map<String, Object>> rootFolders(
            @AuthenticationPrincipal User u
    ) {
        return folders.findByOwnerIdAndParentIdAndDeletedFalse(u.id, null)
                .stream()
                .map(this::folderDto)
                .toList();
    }

    @PostMapping("/folders")
    @Transactional
    Map<String, Object> createFolder(
            @AuthenticationPrincipal User u,
            @Valid @RequestBody FolderReq r
    ) {
        Folder parent = r.parentId() == null ? null : folder(r.parentId());

        if (parent != null) {
            require(u, ItemType.FOLDER, parent.id, true);

            if (!parent.owner.id.equals(u.id)) {
                throw new ApiException(
                        403,
                        "Cannot create a folder inside another user's shared folder"
                );
            }

            if (parent.deleted) {
                throw new ApiException(
                        409,
                        "Cannot create inside a deleted folder"
                );
            }
        }

        Folder f = new Folder();
        f.owner = u;
        f.parent = parent;
        f.name = r.name();

        folders.save(f);
        log(u, "FOLDER_CREATED", ItemType.FOLDER, f.id, f.name);

        return folderDto(f);
    }

    @DeleteMapping("/folders/{id}")
    @Transactional
    void deleteFolder(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        Folder f = folder(id);
        require(u, ItemType.FOLDER, id, true);
        softDeleteFolder(f);
        log(u, "FOLDER_DELETED", ItemType.FOLDER, id, f.name);
    }

    @DeleteMapping("/folders/{id}/permanent")
    @Transactional
    void permanentFolder(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        Folder f = folder(id);
        require(u, ItemType.FOLDER, id, true);

        if (!f.deleted) {
            throw new ApiException(409, "Move folder to trash first");
        }

        permanentFolderTree(f);
        log(u, "FOLDER_PERMANENTLY_DELETED",
                ItemType.FOLDER, id, f.name);
    }

    @GetMapping("/folders/{id}")
    Map<String, Object> folderContents(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        Folder f = folder(id);
        require(u, ItemType.FOLDER, id, false);

        return Map.of(
                "folder", folderDto(f),
                "folders", folders.findByOwnerIdAndParentIdAndDeletedFalse(
                        f.owner.id, id
                ).stream().map(this::folderDto).toList(),
                "files", files.findByOwnerIdAndParentIdAndDeletedFalse(
                        f.owner.id, id
                ).stream().map(this::fileDto).toList(),
                "breadcrumbs", breadcrumbs(f)
        );
    }

    // FILES

    @GetMapping("/files")
    Page<Map<String, Object>> search(
            @AuthenticationPrincipal User u,
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "updatedAt") String sort,
            @RequestParam(defaultValue = "desc") String direction,
            @RequestParam(required = false) UUID tagId,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to
    ) {
        String field = Set.of(
                "name", "size", "createdAt", "updatedAt"
        ).contains(sort) ? sort : "updatedAt";

        List<StoredFile> base =
                files.findByOwnerIdAndDeletedFalseAndNameContainingIgnoreCase(
                        u.id, q, PageRequest.of(0, 1000, Sort.by(field))
                ).getContent();

        Set<UUID> tagged = tagId == null ? null :
                itemTags.findByTagId(tagId).stream()
                        .filter(x -> x.itemType == ItemType.FILE)
                        .map(x -> x.itemId)
                        .collect(java.util.stream.Collectors.toSet());

        List<Map<String, Object>> filtered = base.stream()
                .filter(f -> tagged == null || tagged.contains(f.id))
                .filter(f -> type == null || type.isBlank()
                        || f.contentType.startsWith(type))
                .filter(f -> from == null || !f.createdAt.isBefore(from))
                .filter(f -> to == null || !f.createdAt.isAfter(to))
                .sorted((a, b) -> {
                    Comparable av = (Comparable) (
                            "name".equals(field) ? a.name :
                            "size".equals(field) ? a.size :
                            "createdAt".equals(field) ? a.createdAt :
                            a.updatedAt
                    );

                    Comparable bv = (Comparable) (
                            "name".equals(field) ? b.name :
                            "size".equals(field) ? b.size :
                            "createdAt".equals(field) ? b.createdAt :
                            b.updatedAt
                    );

                    return "asc".equalsIgnoreCase(direction)
                            ? av.compareTo(bv)
                            : bv.compareTo(av);
                })
                .map(this::fileDto)
                .toList();

        int safeSize = Math.min(size, 100);
        int start = Math.min(page * safeSize, filtered.size());
        int end = Math.min(start + safeSize, filtered.size());

        return new PageImpl<>(
                filtered.subList(start, end),
                PageRequest.of(page, safeSize),
                filtered.size()
        );
    }

    @PostMapping("/files/init-upload")
    Map<String, Object> initUpload(
            @AuthenticationPrincipal User u,
            @Valid @RequestBody UploadReq r
    ) {
        if (r.size() > u.quotaBytes - u.usedBytes) {
            throw new ApiException(409, "Storage quota exceeded");
        }

        if (r.size() > 1073741824L) {
            throw new ApiException(413, "Maximum file size is 1 GB");
        }

        String key = "users/" + u.id + "/" +
                UUID.randomUUID() + "-" + safe(r.name());

        return Map.of(
                "storageKey", key,
                "uploadUrl", storage.putUrl(key, r.contentType()),
                "expiresIn", 900
        );
    }

    @PostMapping("/files/complete-upload")
    @Transactional
    Map<String, Object> complete(
            @AuthenticationPrincipal User u,
            @Valid @RequestBody CompleteReq r
    ) {
        if (!r.storageKey().startsWith("users/" + u.id + "/")) {
            throw new ApiException(403, "Invalid storage object owner");
        }

        if (!storage.exists(r.storageKey())) {
            throw new ApiException(
                    400, "Uploaded object was not found in storage"
            );
        }

        if (storage.objectSize(r.storageKey()) != r.size()) {
            throw new ApiException(
                    400, "Uploaded file size does not match metadata"
            );
        }

        Folder p = r.parentId() == null ? null : folder(r.parentId());

        if (p != null) {
            require(u, ItemType.FOLDER, p.id, true);

            if (!p.owner.id.equals(u.id)) {
                throw new ApiException(
                        403,
                        "Cannot upload into another user's shared folder"
                );
            }

            if (p.deleted) {
                throw new ApiException(
                        409, "Cannot upload into a deleted folder"
                );
            }
        }

        StoredFile f = new StoredFile();
        f.owner = u;
        f.parent = p;
        f.name = r.name();
        f.contentType = r.contentType();
        f.size = r.size();
        f.storageKey = r.storageKey();

        files.save(f);

        FileVersion v = new FileVersion();
        v.file = f;
        v.uploader = u;
        v.versionNumber = 1;
        v.storageKey = f.storageKey;
        v.size = f.size;
        v.contentType = f.contentType;

        versions.save(v);

        u.usedBytes += f.size;
        users.save(u);

        log(u, "FILE_UPLOADED", ItemType.FILE, f.id, f.name);

        return fileDto(f);
    }

    @GetMapping("/files/{id}")
    Map<String, Object> file(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        StoredFile f = file(id);
        require(u, ItemType.FILE, id, false);
        return fileDto(f);
    }

    @GetMapping("/files/{id}/download")
    Map<String, Object> download(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        StoredFile f = file(id);
        require(u, ItemType.FILE, id, false);

        log(u, "FILE_DOWNLOADED", ItemType.FILE, id, f.name);

        return Map.of("url", storage.getUrl(f.storageKey));
    }

    @DeleteMapping("/files/{id}")
    void delete(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        StoredFile f = file(id);
        require(u, ItemType.FILE, id, true);

        f.deleted = true;
        f.deletedAt = Instant.now();

        files.save(f);
        log(u, "FILE_DELETED", ItemType.FILE, id, f.name);
    }

    @DeleteMapping("/files/{id}/permanent")
    @Transactional
    void permanentDelete(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        StoredFile f = file(id);
        require(u, ItemType.FILE, id, true);

        if (!f.deleted) {
            throw new ApiException(
                    409,
                    "Move the file to trash before permanent deletion"
            );
        }

        List<FileVersion> fileVersions =
                versions.findByFileIdOrderByVersionNumberDesc(id);

        long released = fileVersions.stream()
                .mapToLong(v -> v.size).sum();

        fileVersions.forEach(v -> {
            storage.delete(v.storageKey);
            versions.delete(v);
        });

        u.usedBytes = Math.max(0, u.usedBytes - released);
        users.save(u);
        files.delete(f);

        log(u, "FILE_PERMANENTLY_DELETED",
                ItemType.FILE, id, f.name);
    }

    @PostMapping("/files/{id}/versions/init-upload")
    Map<String, Object> initVersion(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id,
            @Valid @RequestBody UploadReq r
    ) {
        StoredFile f = file(id);
        require(u, ItemType.FILE, id, true);

        if (r.size() > u.quotaBytes - u.usedBytes) {
            throw new ApiException(409, "Storage quota exceeded");
        }

        String key = "users/" + u.id + "/" +
                UUID.randomUUID() + "-" + safe(r.name());

        return Map.of(
                "storageKey", key,
                "uploadUrl", storage.putUrl(key, r.contentType())
        );
    }

    @PostMapping("/files/{id}/versions/complete")
    @Transactional
    Map<String, Object> completeVersion(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id,
            @Valid @RequestBody VersionReq r
    ) {
        if (!r.storageKey().startsWith("users/" + u.id + "/")) {
            throw new ApiException(403, "Invalid storage object owner");
        }

        if (!storage.exists(r.storageKey())) {
            throw new ApiException(
                    400, "Uploaded object was not found in storage"
            );
        }

        if (storage.objectSize(r.storageKey()) != r.size()) {
            throw new ApiException(
                    400, "Uploaded file size does not match metadata"
            );
        }

        StoredFile f = file(id);
        require(u, ItemType.FILE, id, true);

        FileVersion v = new FileVersion();
        v.file = f;
        v.uploader = u;
        v.versionNumber = f.currentVersion + 1;
        v.storageKey = r.storageKey();
        v.size = r.size();
        v.contentType = r.contentType();

        versions.save(v);

        u.usedBytes += r.size();
        f.size = r.size();
        f.contentType = r.contentType();
        f.storageKey = r.storageKey();
        f.currentVersion = v.versionNumber;
        f.updatedAt = Instant.now();

        files.save(f);
        users.save(u);

        log(u, "VERSION_CREATED",
                ItemType.FILE, id, "v" + v.versionNumber);

        return fileDto(f);
    }

    // ITEM UPDATE AND RESTORE

    @PatchMapping("/items/{type}/{id}")
    @Transactional
    Map<String, Object> update(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id,
            @RequestBody UpdateReq r
    ) {
        require(u, type, id, true);

        if (type == ItemType.FILE) {
            StoredFile f = file(id);

            if (r.name() != null) {
                f.name = r.name();
            }

            if (r.parentId() != null) {
                Folder p = folder(r.parentId());
                require(u, ItemType.FOLDER, p.id, true);

                if (!p.owner.id.equals(f.owner.id)) {
                    throw new ApiException(
                            403,
                            "Cannot move an item into another owner's folder"
                    );
                }

                f.parent = p;
            }

            f.updatedAt = Instant.now();
            files.save(f);

            log(u, "FILE_UPDATED", type, id, f.name);

            return fileDto(f);
        }

        Folder f = folder(id);

        if (r.parentId() != null) {
            Folder p = folder(r.parentId());

            if (p.id.equals(id) || descendant(p, f)) {
                throw new ApiException(
                        400, "Cannot move folder into itself"
                );
            }

            if (!p.owner.id.equals(f.owner.id)) {
                throw new ApiException(
                        403,
                        "Cannot move a folder into another owner's folder"
                );
            }

            f.parent = p;
        }

        if (r.name() != null) {
            f.name = r.name();
        }

        f.updatedAt = Instant.now();
        folders.save(f);

        log(u, "FOLDER_UPDATED", type, id, f.name);

        return folderDto(f);
    }

    @PostMapping("/items/{type}/{id}/restore")
    @Transactional
    void restore(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id
    ) {
        require(u, type, id, true);

        if (type == ItemType.FILE) {
            StoredFile f = file(id);
            f.deleted = false;
            f.deletedAt = null;
            files.save(f);
        } else {
            Folder f = folder(id);
            restoreFolderTree(f);
        }

        log(u, "ITEM_RESTORED", type, id, "");
    }

    @GetMapping("/trash")
    Map<String, Object> trash(@AuthenticationPrincipal User u) {
        return Map.of(
                "files", files.findByOwnerIdAndDeletedTrue(u.id)
                        .stream().map(this::fileDto).toList(),
                "folders", folders.findByOwnerIdAndDeletedTrue(u.id)
                        .stream().map(this::folderDto).toList()
        );
    }

    // SHARING

    @PostMapping("/shares")
    Map<String, Object> share(
            @AuthenticationPrincipal User u,
            @Valid @RequestBody ShareReq r
    ) {
        require(u, r.type(), r.itemId(), true);

        User recipient = users.findByEmailIgnoreCase(r.email())
                .orElseThrow(() ->
                        new ApiException(404, "Recipient not found"));

        Share s = shares.findByItemTypeAndItemIdAndRecipientId(
                r.type(), r.itemId(), recipient.id
        ).orElseGet(Share::new);

        s.itemType = r.type();
        s.itemId = r.itemId();
        s.owner = u;
        s.recipient = recipient;
        s.role = r.role();

        shares.save(s);

        log(u, "ITEM_SHARED", r.type(), r.itemId(), recipient.email);

        return Map.of("id", s.id, "role", s.role);
    }

    @GetMapping("/shares/{type}/{id}")
    List<Map<String, Object>> listShares(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id
    ) {
        require(u, type, id, true);

        return shares.findByItemTypeAndItemId(type, id)
                .stream()
                .<Map<String, Object>>map(s -> Map.of(
                        "id", s.id,
                        "email", s.recipient.email,
                        "displayName", s.recipient.displayName,
                        "role", s.role,
                        "createdAt", s.createdAt
                ))
                .toList();
    }

    @DeleteMapping("/shares/{id}")
    void revokeShare(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        Share s = shares.findById(id)
                .orElseThrow(() -> new ApiException(404, "Share not found"));

        if (!s.owner.id.equals(u.id)) {
            throw new ApiException(
                    403, "Only the owner can revoke shares"
            );
        }

        shares.delete(s);

        log(u, "SHARE_REVOKED",
                s.itemType, s.itemId, s.recipient.email);
    }

    @GetMapping("/shared")
    List<Map<String, Object>> shared(
            @AuthenticationPrincipal User u
    ) {
        return shares.findByRecipientId(u.id)
                .stream()
                .map(s -> s.itemType == ItemType.FILE
                        ? fileDto(file(s.itemId))
                        : folderDto(folder(s.itemId)))
                .toList();
    }

    // PUBLIC LINKS

    @PostMapping("/public-links")
    Map<String, Object> publicLink(
            @AuthenticationPrincipal User u,
            @Valid @RequestBody LinkReq r
    ) {
        require(u, r.type(), r.itemId(), true);

        LinkShare l = new LinkShare();
        l.owner = u;
        l.itemType = r.type();
        l.itemId = r.itemId();
        l.token = UUID.randomUUID().toString().replace("-", "");
        l.expiresAt = r.expiresAt();
        l.passwordHash = r.password() == null
                ? null : encoder.encode(r.password());

        links.save(l);

        log(u, "PUBLIC_LINK_CREATED", r.type(), r.itemId(), "");

        return Map.of(
                "id", l.id,
                "token", l.token,
                "url", "/public/" + l.token
        );
    }

    @GetMapping("/public-links/{type}/{id}")
    List<Map<String, Object>> listLinks(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id
    ) {
        require(u, type, id, true);

        return links.findByItemTypeAndItemId(type, id)
                .stream()
                .<Map<String, Object>>map(l -> Map.of(
                        "id", l.id,
                        "token", l.token,
                        "expiresAt", l.expiresAt == null
                                ? "" : l.expiresAt,
                        "revoked", l.revoked,
                        "createdAt", l.createdAt,
                        "hasPassword", l.passwordHash != null
                ))
                .toList();
    }

    @DeleteMapping("/public-links/{id}")
    void revokeLink(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        LinkShare l = links.findById(id)
                .orElseThrow(() -> new ApiException(404, "Link not found"));

        if (!l.owner.id.equals(u.id)) {
            throw new ApiException(
                    403, "Only owner can revoke link"
            );
        }

        l.revoked = true;
        links.save(l);

        log(u, "PUBLIC_LINK_REVOKED", l.itemType, l.itemId, "");
    }

    @PostMapping("/public/{token}/access")
    Map<String, Object> publicInfo(
            @PathVariable String token,
            @RequestBody(required = false) PasswordReq r
    ) {
        LinkShare l = validLink(token);
        checkLinkPassword(l, r);

        if (l.itemType == ItemType.FILE && file(l.itemId).deleted) {
            throw new ApiException(410, "Shared item is in trash");
        }

        if (l.itemType == ItemType.FOLDER && folder(l.itemId).deleted) {
            throw new ApiException(410, "Shared item is in trash");
        }

        return Map.of(
                "type", l.itemType,
                "item", l.itemType == ItemType.FILE
                        ? fileDto(file(l.itemId))
                        : folderDto(folder(l.itemId))
        );
    }

    @PostMapping("/public/{token}/download")
    Map<String, Object> publicDownload(
            @PathVariable String token,
            @RequestBody(required = false) PasswordReq r
    ) {
        LinkShare l = validLink(token);

        if (l.itemType != ItemType.FILE) {
            throw new ApiException(400, "Folders require browsing");
        }

        checkLinkPassword(l, r);

        if (file(l.itemId).deleted) {
            throw new ApiException(410, "Shared item is in trash");
        }

        return Map.of("url", storage.getUrl(file(l.itemId).storageKey));
    }

    @PostMapping("/public/{token}/browse/{folderId}")
    Map<String, Object> publicBrowse(
            @PathVariable String token,
            @PathVariable UUID folderId,
            @RequestBody(required = false) PasswordReq r
    ) {
        LinkShare l = validLink(token);
        checkLinkPassword(l, r);

        if (l.itemType != ItemType.FOLDER) {
            throw new ApiException(
                    400, "This link does not share a folder"
            );
        }

        Folder root = folder(l.itemId);
        Folder target = folder(folderId);

        if (root.deleted ||
                !descendant(target, root) ||
                target.deleted) {
            throw new ApiException(
                    403, "Folder is outside the shared folder"
            );
        }

        return Map.of(
                "folder", folderDto(target),
                "folders", folders.findByOwnerIdAndParentIdAndDeletedFalse(
                        root.owner.id, target.id
                ).stream().map(this::folderDto).toList(),
                "files", files.findByOwnerIdAndParentIdAndDeletedFalse(
                        root.owner.id, target.id
                ).stream().map(this::fileDto).toList()
        );
    }

    @PostMapping("/public/{token}/files/{fileId}/download")
    Map<String, Object> publicFolderFileDownload(
            @PathVariable String token,
            @PathVariable UUID fileId,
            @RequestBody(required = false) PasswordReq r
    ) {
        LinkShare l = validLink(token);
        checkLinkPassword(l, r);

        StoredFile f = file(fileId);

        boolean allowed = l.itemType == ItemType.FILE &&
                l.itemId.equals(fileId);

        if (l.itemType == ItemType.FOLDER) {
            Folder root = folder(l.itemId);

            for (Folder p = f.parent; p != null; p = p.parent) {
                if (p.id.equals(root.id)) {
                    allowed = true;
                    break;
                }
            }
        }

        if (!allowed || f.deleted ||
                (l.itemType == ItemType.FOLDER &&
                        folder(l.itemId).deleted)) {
            throw new ApiException(
                    403, "File is outside the shared folder"
            );
        }

        return Map.of("url", storage.getUrl(f.storageKey));
    }

    // STARRED ITEMS

    @PostMapping("/items/{type}/{id}/star")
    void star(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id
    ) {
        require(u, type, id, false);

        if (stars.findByUserIdAndItemTypeAndItemId(
                u.id, type, id
        ).isEmpty()) {
            Star s = new Star();
            s.user = u;
            s.itemType = type;
            s.itemId = id;
            stars.save(s);
        }

        log(u, "STARRED", type, id, "");
    }

    @DeleteMapping("/items/{type}/{id}/star")
    void unstar(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id
    ) {
        stars.findByUserIdAndItemTypeAndItemId(u.id, type, id)
                .ifPresent(stars::delete);

        log(u, "UNSTARRED", type, id, "");
    }

    @GetMapping("/starred")
    List<Map<String, Object>> starred(
            @AuthenticationPrincipal User u
    ) {
        return stars.findByUserId(u.id)
                .stream()
                .map(s -> s.itemType == ItemType.FILE
                        ? fileDto(file(s.itemId))
                        : folderDto(folder(s.itemId)))
                .toList();
    }

    @GetMapping("/activities")
    Page<Activity> activity(
            @AuthenticationPrincipal User u,
            @RequestParam(defaultValue = "0") int page
    ) {
        return activities.findByUserId(
                u.id,
                PageRequest.of(
                        page, 30,
                        Sort.by("createdAt").descending()
                )
        );
    }

    // STORAGE PLANS AND QUOTA

    @GetMapping("/plans")
    List<StoragePlan> plans() {
        return plans.findByActiveTrue();
    }

    @PostMapping("/plans/{code}/select")
    Map<String, Object> selectPlan(
            @AuthenticationPrincipal User u,
            @PathVariable String code
    ) {
        StoragePlan p = plans.findByCode(code)
                .orElseThrow(() -> new ApiException(404, "Plan not found"));

        u.plan = p;
        u.quotaBytes = p.quotaBytes;

        users.save(u);

        return quota(u);
    }

    @GetMapping("/quota")
    Map<String, Object> quota(
            @AuthenticationPrincipal User u
    ) {
        return Map.of(
                "plan", u.plan == null ? "Free" : u.plan.name,
                "usedBytes", u.usedBytes,
                "quotaBytes", u.quotaBytes,
                "percent", u.quotaBytes == 0
                        ? 0 : (u.usedBytes * 100 / u.quotaBytes)
        );
    }

    // FILE VERSIONS

    @GetMapping("/files/{id}/versions")
    List<Map<String, Object>> versionHistory(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        require(u, ItemType.FILE, id, false);

        return versions.findByFileIdOrderByVersionNumberDesc(id)
                .stream()
                .<Map<String, Object>>map(v -> Map.of(
                        "id", v.id,
                        "version", v.versionNumber,
                        "size", v.size,
                        "contentType", v.contentType == null
                                ? "" : v.contentType,
                        "createdAt", v.createdAt,
                        "uploader", v.uploader.displayName
                ))
                .toList();
    }

    @GetMapping("/files/{id}/versions/{versionId}/download")
    Map<String, Object> downloadVersion(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id,
            @PathVariable UUID versionId
    ) {
        require(u, ItemType.FILE, id, false);

        FileVersion v = versions.findById(versionId)
                .orElseThrow(() ->
                        new ApiException(404, "Version not found"));

        if (!v.file.id.equals(id)) {
            throw new ApiException(
                    400, "Version does not belong to file"
            );
        }

        return Map.of("url", storage.getUrl(v.storageKey));
    }

    @PostMapping("/files/{id}/versions/{versionId}/restore")
    @Transactional
    Map<String, Object> restoreVersion(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id,
            @PathVariable UUID versionId
    ) {
        StoredFile f = file(id);
        require(u, ItemType.FILE, id, true);

        FileVersion source = versions.findById(versionId)
                .orElseThrow(() ->
                        new ApiException(404, "Version not found"));

        if (!source.file.id.equals(id)) {
            throw new ApiException(
                    400, "Version does not belong to file"
            );
        }

        FileVersion v = new FileVersion();
        v.file = f;
        v.uploader = u;
        v.versionNumber = f.currentVersion + 1;
        v.storageKey = source.storageKey;
        v.size = source.size;
        v.contentType = source.contentType;

        versions.save(v);

        u.usedBytes += source.size;
        f.storageKey = source.storageKey;
        f.size = source.size;
        f.contentType = source.contentType;
        f.currentVersion = v.versionNumber;

        files.save(f);
        users.save(u);

        log(u, "VERSION_RESTORED",
                ItemType.FILE, id, "v" + source.versionNumber);

        return fileDto(f);
    }

    // TAGS

    @PostMapping("/tags")
    Map<String, Object> createTag(
            @AuthenticationPrincipal User u,
            @Valid @RequestBody TagReq r
    ) {
        Tag t = new Tag();
        t.owner = u;
        t.name = r.name();

        if (r.color() != null) {
            t.color = r.color();
        }

        tags.save(t);

        return Map.of(
                "id", t.id,
                "name", t.name,
                "color", t.color == null ? "" : t.color
        );
    }

    // SECURITY FIX: Never return the full Tag entity.
    @GetMapping("/tags")
    List<Map<String, Object>> listTags(
            @AuthenticationPrincipal User u
    ) {
        return tags.findByOwnerId(u.id)
                .stream()
                .map(t -> Map.<String, Object>of(
                        "id", t.id,
                        "name", t.name,
                        "color", t.color == null ? "" : t.color
                ))
                .toList();
    }

    @GetMapping("/items/{type}/{id}/tags")
    List<Map<String, Object>> itemTags(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id
    ) {
        require(u, type, id, false);

        return itemTags.findByItemTypeAndItemId(type, id)
                .stream()
                .<Map<String, Object>>map(x -> Map.of(
                        "id", x.tag.id,
                        "name", x.tag.name,
                        "color", x.tag.color == null ? "" : x.tag.color
                ))
                .toList();
    }

    @PostMapping("/items/{type}/{id}/tags/{tagId}")
    void assignTag(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id,
            @PathVariable UUID tagId
    ) {
        require(u, type, id, true);

        Tag tag = tags.findById(tagId)
                .orElseThrow(() -> new ApiException(404, "Tag not found"));

        if (!tag.owner.id.equals(u.id)) {
            throw new ApiException(403, "Tag belongs to another user");
        }

        ItemTag it = new ItemTag();
        it.tag = tag;
        it.itemType = type;
        it.itemId = id;

        itemTags.save(it);
    }

    @DeleteMapping("/items/{type}/{id}/tags/{tagId}")
    void removeTag(
            @AuthenticationPrincipal User u,
            @PathVariable ItemType type,
            @PathVariable UUID id,
            @PathVariable UUID tagId
    ) {
        require(u, type, id, true);

        itemTags.findByItemTypeAndItemId(type, id)
                .stream()
                .filter(x -> x.tag.id.equals(tagId))
                .findFirst()
                .ifPresent(itemTags::delete);
    }

    // SECURITY FIX: Return a safe DTO instead of Tag entity.
    @PatchMapping("/tags/{id}")
    Map<String, Object> updateTag(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id,
            @Valid @RequestBody TagReq r
    ) {
        Tag t = tags.findById(id)
                .orElseThrow(() -> new ApiException(404, "Tag not found"));

        if (!t.owner.id.equals(u.id)) {
            throw new ApiException(403, "Not your tag");
        }

        t.name = r.name();

        if (r.color() != null) {
            t.color = r.color();
        }

        tags.save(t);

        return Map.of(
                "id", t.id,
                "name", t.name,
                "color", t.color == null ? "" : t.color
        );
    }

    @DeleteMapping("/tags/{id}")
    void deleteTag(
            @AuthenticationPrincipal User u,
            @PathVariable UUID id
    ) {
        Tag t = tags.findById(id)
                .orElseThrow(() -> new ApiException(404, "Tag not found"));

        if (!t.owner.id.equals(u.id)) {
            throw new ApiException(403, "Not your tag");
        }

        tags.delete(t);
    }

    // RESPONSE HELPERS

    private Map<String, Object> auth(User u) {
        return Map.of(
                "token", jwt.issue(u),
                "user", user(u)
        );
    }

    private Map<String, Object> user(User u) {
        return Map.of(
                "id", u.id,
                "email", u.email,
                "displayName", u.displayName,
                "quotaBytes", u.quotaBytes,
                "usedBytes", u.usedBytes
        );
    }

    private Folder folder(UUID id) {
        return folders.findById(id)
                .orElseThrow(() -> new ApiException(404, "Folder not found"));
    }

    private StoredFile file(UUID id) {
        return files.findById(id)
                .orElseThrow(() -> new ApiException(404, "File not found"));
    }

    private void softDeleteFolder(Folder f) {
        f.deleted = true;
        f.deletedAt = Instant.now();
        folders.save(f);

        folders.findByOwnerIdAndParentIdAndDeletedFalse(
                f.owner.id, f.id
        ).forEach(this::softDeleteFolder);

        files.findByOwnerIdAndParentIdAndDeletedFalse(
                f.owner.id, f.id
        ).forEach(x -> {
            x.deleted = true;
            x.deletedAt = Instant.now();
            files.save(x);
        });
    }

    private void restoreFolderTree(Folder f) {
        f.deleted = false;
        f.deletedAt = null;
        folders.save(f);

        folders.findByOwnerIdAndParentIdAndDeletedTrue(
                f.owner.id, f.id
        ).forEach(this::restoreFolderTree);

        files.findByOwnerIdAndParentIdAndDeletedTrue(
                f.owner.id, f.id
        ).forEach(x -> {
            x.deleted = false;
            x.deletedAt = null;
            files.save(x);
        });
    }

    private void permanentFolderTree(Folder f) {
        folders.findByOwnerIdAndParentId(f.owner.id, f.id)
                .forEach(this::permanentFolderTree);

        files.findByOwnerIdAndParentId(f.owner.id, f.id)
                .forEach(x -> {
                    List<FileVersion> vs =
                            versions.findByFileIdOrderByVersionNumberDesc(x.id);

                    long released = vs.stream()
                            .mapToLong(v -> v.size).sum();

                    vs.forEach(v -> {
                        storage.delete(v.storageKey);
                        versions.delete(v);
                    });

                    x.owner.usedBytes = Math.max(
                            0, x.owner.usedBytes - released
                    );

                    users.save(x.owner);
                    files.delete(x);
                });

        folders.delete(f);
    }

    private void require(
            User u,
            ItemType t,
            UUID id,
            boolean write
    ) {
        UUID owner = t == ItemType.FILE
                ? file(id).owner.id
                : folder(id).owner.id;

        if (owner.equals(u.id)) {
            return;
        }

        Share s = shares.findByItemTypeAndItemIdAndRecipientId(
                t, id, u.id
        ).orElse(null);

        if (s == null && t == ItemType.FILE) {
            Folder p = file(id).parent;

            while (p != null && s == null) {
                s = shares.findByItemTypeAndItemIdAndRecipientId(
                        ItemType.FOLDER, p.id, u.id
                ).orElse(null);

                p = p.parent;
            }
        }

        if (s == null && t == ItemType.FOLDER) {
            for (Folder p = folder(id).parent;
                 p != null && s == null;
                 p = p.parent) {

                s = shares.findByItemTypeAndItemIdAndRecipientId(
                        ItemType.FOLDER, p.id, u.id
                ).orElse(null);
            }
        }

        if (s == null) {
            throw new ApiException(403, "You do not have access");
        }

        if (write && s.role != Role.EDITOR) {
            throw new ApiException(403, "Editor permission required");
        }
    }

    private boolean descendant(
            Folder possibleChild,
            Folder ancestor
    ) {
        for (Folder p = possibleChild; p != null; p = p.parent) {
            if (p.id.equals(ancestor.id)) {
                return true;
            }
        }

        return false;
    }

    private List<Map<String, Object>> breadcrumbs(Folder f) {
        List<Map<String, Object>> x = new ArrayList<>();

        for (Folder p = f; p != null; p = p.parent) {
            x.add(0, folderDto(p));
        }

        return x;
    }

    private Map<String, Object> folderDto(Folder f) {
        return Map.of(
                "id", f.id,
                "name", f.name,
                "parentId", f.parent == null ? "" : f.parent.id,
                "createdAt", f.createdAt,
                "deleted", f.deleted,
                "type", "FOLDER"
        );
    }

    private Map<String, Object> fileDto(StoredFile f) {
        return Map.of(
                "id", f.id,
                "name", f.name,
                "parentId", f.parent == null ? "" : f.parent.id,
                "size", f.size,
                "contentType", f.contentType == null ? "" : f.contentType,
                "version", f.currentVersion,
                "deleted", f.deleted,
                "type", "FILE",
                "updatedAt", f.updatedAt
        );
    }

    private void checkLinkPassword(LinkShare l, PasswordReq r) {
        if (l.passwordHash != null &&
                (r == null ||
                        r.password() == null ||
                        !encoder.matches(r.password(), l.passwordHash))) {
            throw new ApiException(
                    401, "Password required or incorrect"
            );
        }
    }

    private LinkShare validLink(String t) {
        LinkShare l = links.findByToken(t)
                .orElseThrow(() -> new ApiException(404, "Link not found"));

        if (l.revoked ||
                (l.expiresAt != null &&
                        l.expiresAt.isBefore(Instant.now()))) {
            throw new ApiException(
                    410, "Link has expired or was revoked"
            );
        }

        return l;
    }

    private String hash(String token) {
        try {
            var md = java.security.MessageDigest.getInstance("SHA-256");

            return java.util.HexFormat.of().formatHex(
                    md.digest(token.getBytes(
                            java.nio.charset.StandardCharsets.UTF_8
                    ))
            );

        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private String safe(String n) {
        return n.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void log(
            User u,
            String a,
            ItemType t,
            UUID id,
            String d
    ) {
        Activity x = new Activity();
        x.user = u;
        x.action = a;
        x.itemType = t;
        x.itemId = id;
        x.details = d;
        activities.save(x);
    }

    // REQUEST RECORDS

    record Register(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 2, max = 80) String name,
            @NotBlank @Size(min = 8, max = 100) String password
    ) {}

    record Login(
            @NotBlank @Email String email,
            @NotBlank String password
    ) {}

    record FolderReq(
            @NotBlank @Size(max = 255) String name,
            UUID parentId
    ) {}

    record UploadReq(
            @NotBlank String name,
            @NotBlank String contentType,
            @Positive long size
    ) {}

    record CompleteReq(
            @NotBlank String name,
            @NotBlank String contentType,
            @Positive long size,
            @NotBlank String storageKey,
            UUID parentId
    ) {}

    record VersionReq(
            @NotBlank String contentType,
            @Positive long size,
            @NotBlank String storageKey
    ) {}

    record UpdateReq(
            @Size(max = 255) String name,
            UUID parentId
    ) {}

    record ShareReq(
            @NotNull ItemType type,
            @NotNull UUID itemId,
            @NotBlank @Email String email,
            @NotNull Role role
    ) {}

    record LinkReq(
            @NotNull ItemType type,
            @NotNull UUID itemId,
            Instant expiresAt,
            String password
    ) {}

    record PasswordReq(String password) {}

    record TagReq(
            @NotBlank @Size(max = 64) String name,
            String color
    ) {}
}

class ApiException extends RuntimeException {

    final int status;

    ApiException(int s, String m) {
        super(m);
        status = s;
    }
}
