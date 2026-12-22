package com.naneozim.item.domain;

import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import org.hibernate.annotations.Formula;

/**
 * 짐(GLOSSARY Item). 분류와 관계없이 item 테이블 하나이고, 분류마다 클래스를 나눈다(ADR 0006). 여행방·멤버·품목은 ID로만 가리킨다(ADR
 * 0007).
 */
@Entity
@Table(name = "item")
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
@DiscriminatorColumn(name = "category", discriminatorType = DiscriminatorType.STRING, length = 20)
public abstract class Item {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "item_seq")
  @SequenceGenerator(name = "item_seq", sequenceName = "item_seq", allocationSize = 50)
  private Long id;

  @Column(name = "trip_id", nullable = false)
  private long tripId;

  @Column(nullable = false, length = 20)
  private String name;

  /** 이름과 맞는 품목. 없으면 null. */
  @Column(name = "catalog_item_id")
  private Long catalogItemId;

  /**
   * 품목의 표준명. 응답(ItemResponse.catalogItem)에만 쓰고 DB에는 catalog_item_id만 쓴다. 읽을 때 catalog_item에서 가져오고,
   * 만들거나 품목을 바꾼 직후에는 아직 읽지 않았으므로 정한 쪽이 함께 넣는다.
   */
  @Formula("(select c.name from catalog_item c where c.id = catalog_item_id)")
  private String catalogItemName;

  @Version private long version;

  @Column(name = "created_at", nullable = false)
  private Instant createdAt;

  @Column(name = "updated_at", nullable = false)
  private Instant updatedAt;

  protected Item() {}

  protected Item(long tripId, String name, Long catalogItemId) {
    this.tripId = tripId;
    this.name = name;
    this.catalogItemId = catalogItemId;
    this.createdAt = Instant.now();
    this.updatedAt = createdAt;
  }

  public abstract ItemCategory getCategory();

  /** 이름과 다시 찾은 품목(번호·표준명). 무게는 분류마다 값을 가진 쪽이 바꾼다. */
  public void rename(String name, Long catalogItemId, String catalogItemName) {
    this.name = name;
    this.catalogItemId = catalogItemId;
    this.catalogItemName = catalogItemName;
  }

  /** 새로 만든 짐의 품목 표준명. 만든 쪽이 품목을 찾았으니 넣는다. */
  public void knowCatalogItemName(String catalogItemName) {
    this.catalogItemName = catalogItemName;
  }

  @PreUpdate
  void touch() {
    updatedAt = Instant.now();
  }

  public Long getId() {
    return id;
  }

  public long getTripId() {
    return tripId;
  }

  public String getName() {
    return name;
  }

  public Long getCatalogItemId() {
    return catalogItemId;
  }

  public String getCatalogItemName() {
    return catalogItemName;
  }

  public long getVersion() {
    return version;
  }
}
