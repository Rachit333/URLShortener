//package com.spidlily.urlshortener.entity;
//
//
//import jakarta.persistence.*;
//import lombok.AllArgsConstructor;
//import lombok.Getter;
//import lombok.NoArgsConstructor;
//import lombok.Setter;
//
//import java.time.LocalDateTime;
//
//@Entity
//@Table(name = "urls")
//@Getter
//@Setter
//@NoArgsConstructor
//@AllArgsConstructor
//public class Url {
//
//    @Id
//    @GeneratedValue(strategy = GenerationType.IDENTITY)
//    private Long id;
//
//    @ManyToOne(fetch = FetchType.LAZY)
//    @JoinColumn(name = "user_id",  nullable = false)
//    private User user;
//
//    @Column(nullable = false, columnDefinition = "TEXT")
//    private String originalUrl;
//
//    @Column(unique = true, nullable = false, length = 255)
//    private String shortCode;
//
//    @Column(nullable = false)
//    private boolean isExpirable;
//
//    @Column(nullable = false)
//    private boolean isActive;
//
//    private boolean passwordProtected;
//    private String passwordHash;
//
//    private Long clickCount;
//    private LocalDateTime expiresAt;
//    private LocalDateTime createdAt;
//}


package com.spidlily.urlshortener.entity;


import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "urls")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Url {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id",  nullable = false)
    private User user;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String originalUrl;

    @Column(unique = true, nullable = false, length = 255)
    private String shortCode;

    @Column(name = "is_expirable", nullable = false)
    private boolean expirable;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    private boolean passwordProtected;
    private String passwordHash;

    private Long clickCount;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
}