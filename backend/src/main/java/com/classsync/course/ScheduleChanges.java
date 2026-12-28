package com.classsync.course;

import com.classsync.user.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Every write to courses must call this. It is the one place that keeps the cache correct. */
@Component
public class ScheduleChanges {

    private final UserRepository users;
    private final ApplicationEventPublisher events;

    ScheduleChanges(UserRepository users, ApplicationEventPublisher events) {
        this.users = users;
        this.events = events;
    }

    /** MANDATORY: fail loudly if called outside a transaction, where the version could drift from the data. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(long studentId) {
        users.incrementScheduleVersion(studentId);
        events.publishEvent(new ScheduleChangedEvent(studentId));
    }
}
