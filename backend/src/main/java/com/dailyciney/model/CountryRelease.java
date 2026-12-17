package com.dailyciney.model;

import jakarta.persistence.*;
import java.time.LocalDate;

@Entity
@Table(name = "country_releases", indexes = {
        @Index(name = "idx_cr_date", columnList = "releaseDate"),
        @Index(name = "idx_cr_country", columnList = "countryCode"),
        @Index(name = "idx_cr_continent", columnList = "continent")
})
public class CountryRelease {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id", nullable = false)
    private Movie movie;

    @Column(nullable = false, length = 8)
    private String countryCode;

    @Column(nullable = false, length = 120)
    private String countryName;

    @Column(nullable = false, length = 60)
    private String continent;

    @Column(nullable = false)
    private LocalDate releaseDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ReleaseType releaseType = ReleaseType.THEATRICAL;

    @Column(length = 32)
    private String certification;

    @Column(length = 255)
    private String note;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public Movie getMovie() { return movie; }
    public void setMovie(Movie movie) { this.movie = movie; }

    public String getCountryCode() { return countryCode; }
    public void setCountryCode(String countryCode) { this.countryCode = countryCode; }

    public String getCountryName() { return countryName; }
    public void setCountryName(String countryName) { this.countryName = countryName; }

    public String getContinent() { return continent; }
    public void setContinent(String continent) { this.continent = continent; }

    public LocalDate getReleaseDate() { return releaseDate; }
    public void setReleaseDate(LocalDate releaseDate) { this.releaseDate = releaseDate; }

    public ReleaseType getReleaseType() { return releaseType; }
    public void setReleaseType(ReleaseType releaseType) { this.releaseType = releaseType; }

    public String getCertification() { return certification; }
    public void setCertification(String certification) { this.certification = certification; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
