import { describe, expect, it } from "vitest";
import type { Course, Day } from "./api";
import { placeCourses, visibleDays, visibleHours } from "./calendar";

let nextId = 1;
const course = (startTime: string, endTime: string, day: Day = "MONDAY"): Course => ({
  id: nextId++,
  code: "C",
  title: "Course",
  day,
  startTime,
  endTime,
  location: null,
  version: 0,
});

const lanes = (courses: Course[]) => placeCourses(courses).map((p) => `${p.lane + 1}/${p.lanes}`);

describe("placeCourses", () => {
  it("gives courses that do not overlap the full width", () => {
    expect(lanes([course("09:00", "10:00"), course("10:00", "11:00")])).toEqual(["1/1", "1/1"]);
  });

  it("puts overlapping courses side by side", () => {
    expect(lanes([course("09:00", "10:30"), course("10:00", "11:00")])).toEqual(["1/2", "2/2"]);
  });

  it("reuses a lane once it is free", () => {
    // B overlaps both A and C, but A and C do not overlap, so two lanes are enough.
    expect(lanes([course("09:00", "10:00"), course("09:30", "11:00"), course("10:00", "11:00")])).toEqual([
      "1/2",
      "2/2",
      "1/2",
    ]);
  });

  it("does not let a morning conflict narrow the afternoon", () => {
    expect(lanes([course("09:00", "10:00"), course("09:00", "10:00"), course("14:00", "15:00")])).toEqual([
      "1/2",
      "2/2",
      "1/1",
    ]);
  });
});

describe("visible range", () => {
  it("defaults to a normal week and grows when needed", () => {
    expect(visibleHours([])).toEqual({ from: 8, to: 18 });
    expect(visibleHours([course("07:30", "20:15")])).toEqual({ from: 7, to: 21 });
    expect(visibleDays([])).toHaveLength(5);
    expect(visibleDays([course("09:00", "10:00", "SUNDAY")]).at(-1)).toBe("SUNDAY");
  });
});
