package org.atlas.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * Stores both problem-tree text answers and 1-5 rating answers scoped to one owner account.
 */
@Entity
@Table(name = "answer", uniqueConstraints = {
        @UniqueConstraint(name = "uk_answer_owner_question", columnNames = {"user_id", "question_id"})
})
public class Answer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User owner;

    @Column(name = "question_id", nullable = false, length = 100)
    private String questionId;

    @Column(nullable = true)
    private Integer rating;

    @Column(nullable = true, length = 2000)
    private String text;

    protected Answer() {
        // Required by JPA
    }

    public Answer(User owner, String questionId) {
        this.owner = owner;
        this.questionId = questionId;
    }

    public Answer(String questionId) {
        this.questionId = questionId;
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

    public String getQuestionId() {
        return questionId;
    }

    public Integer getRating() {
        return rating;
    }

    public void setRating(Integer rating) {
        this.rating = rating;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }
}
