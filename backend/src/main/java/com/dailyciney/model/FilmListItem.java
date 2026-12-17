package com.dailyciney.model;

import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
@Table(name = "film_list_items", indexes = {
        @Index(name = "idx_item_list", columnList = "list_id"),
        @Index(name = "idx_item_movie", columnList = "movie_id")
})
public class FilmListItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "list_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private FilmList list;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "movie_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Movie movie;

    private int position;

    @Column(length = 500)
    private String note;

    public Long getId() { return id; }
    public FilmList getList() { return list; }
    public void setList(FilmList list) { this.list = list; }
    public Movie getMovie() { return movie; }
    public void setMovie(Movie movie) { this.movie = movie; }
    public int getPosition() { return position; }
    public void setPosition(int position) { this.position = position; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
}
