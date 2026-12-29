package org.atlas.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.atlas.auth.User;

/**
 * NGO profile owned by a single authenticated user account.
 */
@Entity
@Table(name = "ngo_profile", uniqueConstraints = {
        @UniqueConstraint(name = "uk_ngo_profile_owner", columnNames = "user_id")
})
public class NgoProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User owner;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 50)
    private String size;

    @Column(name = "focus_areas", length = 300)
    private String focusAreas;

    @Column(nullable = false, length = 150)
    private String location;

    @Column(nullable = false, length = 40)
    private String sector;

    @Column(name = "tech_support", length = 250)
    private String techSupport;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private InternetQuality internet;

    @Column(length = 200)
    private String languages;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private SmartphoneAccess smartphones;

    @Column(name = "donor_reports", length = 500)
    private String donorReports;

    public NgoProfile() {
        // Default constructor for JPA and service creation
    }

    public Long getId() {
        return id;
    }

    public User getOwner() {
        return owner;
    }

    public void setOwner(User owner) {
        this.owner = owner;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSize() {
        return size;
    }

    public void setSize(String size) {
        this.size = size;
    }

    public String getFocusAreas() {
        return focusAreas;
    }

    public void setFocusAreas(String focusAreas) {
        this.focusAreas = focusAreas;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public String getSector() {
        return sector;
    }

    public void setSector(String sector) {
        this.sector = sector;
    }

    public String getTechSupport() {
        return techSupport;
    }

    public void setTechSupport(String techSupport) {
        this.techSupport = techSupport;
    }

    public InternetQuality getInternet() {
        return internet;
    }

    public void setInternet(InternetQuality internet) {
        this.internet = internet;
    }

    public String getLanguages() {
        return languages;
    }

    public void setLanguages(String languages) {
        this.languages = languages;
    }

    public SmartphoneAccess getSmartphones() {
        return smartphones;
    }

    public void setSmartphones(SmartphoneAccess smartphones) {
        this.smartphones = smartphones;
    }

    public String getDonorReports() {
        return donorReports;
    }

    public void setDonorReports(String donorReports) {
        this.donorReports = donorReports;
    }
}
