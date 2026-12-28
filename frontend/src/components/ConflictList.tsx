import type { Course, Schedule } from "../api";
import { dayName } from "../calendar";

export function ConflictList({ schedule, onEdit }: { schedule: Schedule; onEdit: (course: Course) => void }) {
  if (schedule.conflicts.length === 0) {
    return schedule.courses.length > 0 ? <p className="notice ok">No time conflicts this week.</p> : null;
  }
  const byId = new Map(schedule.courses.map((course) => [course.id, course]));
  const count = schedule.conflicts.length;
  return (
    <section className="notice warning" aria-label="Time conflicts">
      <h2>{count === 1 ? "1 time conflict" : `${count} time conflicts`}</h2>
      <ul>
        {schedule.conflicts.map((conflict) => {
          const first = byId.get(conflict.firstCourseId);
          const second = byId.get(conflict.secondCourseId);
          if (!first || !second) return null;
          return (
            <li key={`${first.id}-${second.id}`}>
              <span>
                <strong>{first.code}</strong> and <strong>{second.code}</strong> overlap on {dayName(conflict.day)},{" "}
                {conflict.overlapStart}–{conflict.overlapEnd}
              </span>
              <span className="actions">
                <button onClick={() => onEdit(first)}>Edit {first.code}</button>
                <button onClick={() => onEdit(second)}>Edit {second.code}</button>
              </span>
            </li>
          );
        })}
      </ul>
    </section>
  );
}
