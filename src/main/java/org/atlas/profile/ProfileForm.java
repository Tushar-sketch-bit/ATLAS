package org.atlas.profile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Form-backing DTO for creating or updating the single NGO profile.
 */
public class ProfileForm {

    @NotBlank(message = "Please enter your organisation name.")
    @Size(max = 150, message = "Organisation name must be 150 characters or fewer.")
    private String name;

    @NotBlank(message = "Please select your team size.")
    @Size(max = 50, message = "Team size must be 50 characters or fewer.")
    private String size;

    @Size(max = 300, message = "Focus areas must be 300 characters or fewer.")
    private String focusAreas;

    @NotBlank(message = "Please enter your location.")
    @Size(max = 150, message = "Location must be 150 characters or fewer.")
    private String location;

    @NotBlank(message = "Please select a sector.")
    @Pattern(regexp = "education", message = "Only the Education sector is available in this prototype.")
    private String sector = "education";

    @Size(max = 250, message = "Tech support description must be 250 characters or fewer.")
    private String techSupport;

    @NotNull(message = "Please choose your typical internet reliability.")
    private InternetQuality internet;

    @Size(max = 200, message = "Languages must be 200 characters or fewer.")
    private String languages;

    @NotNull(message = "Please choose staff smartphone access.")
    private SmartphoneAccess smartphones;

    @Size(max = 500, message = "Donor reporting notes must be 500 characters or fewer.")
    private String donorReports;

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
