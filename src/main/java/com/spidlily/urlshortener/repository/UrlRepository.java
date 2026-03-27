//package com.spidlily.urlshortener.repository;
//
//import com.spidlily.urlshortener.entity.Url;
//import org.springframework.data.domain.Page;
//import org.springframework.data.domain.Pageable;
//import org.springframework.data.jpa.repository.JpaRepository;
//import org.springframework.data.jpa.repository.Modifying;
//import org.springframework.data.jpa.repository.Query;
//import org.springframework.data.repository.query.Param;
//import org.springframework.transaction.annotation.Transactional;
//
//import java.util.List;
//import java.util.Optional;
//
//public interface UrlRepository extends JpaRepository<Url, Long> {
//    Optional<Url> findByShortCode(String id);
//    Optional<Url> findByOriginalUrlAndUserId(String originalUrl, Long userId);
//    Optional<Url> findByShortCodeAndUserId(String shortCode, Long userId);
//    boolean existsByShortCode(String shortCode);
//    List<Url> findAllByUserIdOrderByCreatedAtDesc(Long userId);
//
//    @Query("SELECT u.shortCode FROM Url u WHERE u.user.id = :userId")
//    List<String> findAllByUserId(@Param("userId") Long userId);
//
//    @Query("SELECT u FROM Url u WHERE u.user.id = :userId " +
//            "AND (:search IS NULL OR LOWER(u.originalUrl) LIKE LOWER(CONCAT('%', :search, '%')))")
//        Page<Url> findAllByUserIdWithSearch(
//            @Param("userId") Long userId,
//            @Param("search") String search,
//            Pageable pageable
//    );
//
//    @Modifying
//    @Transactional
//    @Query("UPDATE Url u SET u.clickCount = u.clickCount + :clicks WHERE u.shortCode = :shortCode")
//    void incrementClickCount(@Param("shortCode") String shortCode, @Param("clicks") long clicks);
//
//    @Modifying
//    @Transactional
//    void deleteByShortCodeAndUserId(String shortCode, Long userId);
//}

package com.spidlily.urlshortener.repository;

import com.spidlily.urlshortener.entity.Url;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

public interface UrlRepository extends JpaRepository<Url, Long> {
    Optional<Url> findByShortCode(String id);
    Optional<Url> findByOriginalUrlAndUserId(String originalUrl, Long userId);
    Optional<Url> findByShortCodeAndUserId(String shortCode, Long userId);
    boolean existsByShortCode(String shortCode);
    List<Url> findAllByUserIdOrderByCreatedAtDesc(Long userId);

    @Query("SELECT u.shortCode FROM Url u WHERE u.user.id = :userId")
    List<String> findAllByUserId(@Param("userId") Long userId);

    @Query("SELECT u FROM Url u WHERE u.user.id = :userId " +
            "AND (:pattern IS NULL OR LOWER(u.originalUrl) LIKE :pattern)")
    Page<Url> findAllByUserIdWithSearch(
            @Param("userId") Long userId,
            @Param("pattern") String pattern,
            Pageable pageable
    );

    @Modifying
    @Transactional
    @Query("UPDATE Url u SET u.clickCount = u.clickCount + :clicks WHERE u.shortCode = :shortCode")
    void incrementClickCount(@Param("shortCode") String shortCode, @Param("clicks") long clicks);

    @Modifying
    @Transactional
    void deleteByShortCodeAndUserId(String shortCode, Long userId);

    @Modifying
    @Transactional
    @Query("UPDATE Url u SET u.active = false " +
            "WHERE u.shortCode = :shortCode AND u.user.id = :userId AND u.active = true")
    int deactivateIfActive(@Param("shortCode") String shortCode, @Param("userId") Long userId);
}