package com.classsync.course;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.DayOfWeek;
import java.time.LocalTime;

/** One weekly meeting of a course. */
@Entity
@Table(name = "courses")
public class Course {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long studentId;
    private String code;
    private String title;

    @Enumerated(EnumType.STRING)
    private DayOfWeek day;

    private LocalTime startTime;
    private LocalTime endTime;
    private String location;

    /** Hibernate adds "AND version = ?" to each UPDATE and DELETE, and fails if no row matched. */
    @Version
    private Long version;

    protected Course() {} // for JPA

    public Course(Long studentId, CourseInput input) {
        this.studentId = studentId;
        apply(input);
    }

    public final void apply(CourseInput input) {
        this.code = input.code();
        this.title = input.title();
        this.day = input.day();
        this.startTime = input.startTime();
        this.endTime = input.endTime();
        this.location = input.location();
    }

    public Long getId() {
        return id;
    }

    public Long getStudentId() {
        return studentId;
    }

    public String getCode() {
        return code;
    }

    public String getTitle() {
        return title;
    }

    public DayOfWeek getDay() {
        return day;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public String getLocation() {
        return location;
    }

    public Long getVersion() {
        return version;
    }
}
