package com.teambaki.pulsegrid.entity;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "relief_hubs")
public class ReliefHub {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(nullable = false, length = 100)
    private String city;

    @Column(name = "item_name", nullable = false, length = 120)
    private String itemName;

    @Column(name = "available_qty", nullable = false)
    private Integer availableQty;

    @Column(name = "distance_km", nullable = false)
    private Double distanceKm;

    @Column(name = "contact_phone", nullable = false, length = 40)
    private String contactPhone;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public ReliefHub() {}

    public ReliefHub(String name, String city, String itemName, Integer availableQty, Double distanceKm, String contactPhone) {
        this.name = name;
        this.city = city;
        this.itemName = itemName;
        this.availableQty = availableQty;
        this.distanceKm = distanceKm;
        this.contactPhone = contactPhone;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }
    public Integer getAvailableQty() { return availableQty; }
    public void setAvailableQty(Integer availableQty) { this.availableQty = availableQty; }
    public Double getDistanceKm() { return distanceKm; }
    public void setDistanceKm(Double distanceKm) { this.distanceKm = distanceKm; }
    public String getContactPhone() { return contactPhone; }
    public void setContactPhone(String contactPhone) { this.contactPhone = contactPhone; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
