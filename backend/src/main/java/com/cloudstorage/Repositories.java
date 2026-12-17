package com.cloudstorage;
import org.springframework.data.domain.*; import org.springframework.data.jpa.repository.*; import java.util.*;
interface UserRepository extends JpaRepository<User,UUID>{ Optional<User> findByEmailIgnoreCase(String email); }
interface StoragePlanRepository extends JpaRepository<StoragePlan,UUID>{ Optional<StoragePlan> findByCode(String code); List<StoragePlan> findByActiveTrue(); }
interface FolderRepository extends JpaRepository<Folder,UUID>{ List<Folder> findByOwnerIdAndParentIdAndDeletedFalse(UUID owner, UUID parent); List<Folder> findByOwnerIdAndParentIdAndDeletedTrue(UUID owner, UUID parent); List<Folder> findByOwnerIdAndParentId(UUID owner, UUID parent); List<Folder> findByOwnerIdAndDeletedTrue(UUID owner); }
interface FileRepository extends JpaRepository<StoredFile,UUID>, JpaSpecificationExecutor<StoredFile>{ Page<StoredFile> findByOwnerIdAndDeletedFalseAndNameContainingIgnoreCase(UUID owner,String name, Pageable p); List<StoredFile> findByOwnerIdAndParentIdAndDeletedFalse(UUID owner,UUID parent); List<StoredFile> findByOwnerIdAndParentIdAndDeletedTrue(UUID owner,UUID parent); List<StoredFile> findByOwnerIdAndParentId(UUID owner,UUID parent); List<StoredFile> findByOwnerIdAndDeletedTrue(UUID owner); }
interface VersionRepository extends JpaRepository<FileVersion,UUID>{ List<FileVersion> findByFileIdOrderByVersionNumberDesc(UUID file); }
interface ShareRepository extends JpaRepository<Share,UUID>{ Optional<Share> findByItemTypeAndItemIdAndRecipientId(ItemType t,UUID i,UUID r); List<Share> findByRecipientId(UUID r); List<Share> findByItemTypeAndItemId(ItemType t,UUID i); }
interface LinkShareRepository extends JpaRepository<LinkShare,UUID>{ Optional<LinkShare> findByToken(String token); List<LinkShare> findByItemTypeAndItemId(ItemType t,UUID id); }
interface StarRepository extends JpaRepository<Star,UUID>{ Optional<Star> findByUserIdAndItemTypeAndItemId(UUID u,ItemType t,UUID i); List<Star> findByUserId(UUID u); }
interface ActivityRepository extends JpaRepository<Activity,UUID>{ Page<Activity> findByUserId(UUID u, Pageable p); }
interface TagRepository extends JpaRepository<Tag,UUID>{ List<Tag> findByOwnerId(UUID u); }
interface ItemTagRepository extends JpaRepository<ItemTag,UUID>{ List<ItemTag> findByItemTypeAndItemId(ItemType t,UUID id); List<ItemTag> findByTagId(UUID tagId); }

interface RevokedTokenRepository extends JpaRepository<RevokedToken,UUID>{ boolean existsByTokenHash(String tokenHash); }
