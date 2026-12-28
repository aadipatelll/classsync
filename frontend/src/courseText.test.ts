import { describe, expect, it } from "vitest";
import { parseCourseText } from "./courseText";

const times = (text: string) =>
  parseCourseText(text).meetings.map((m) => `${m.day.slice(0, 3)} ${m.startTime}-${m.endTime}`);

describe("parseCourseText", () => {
  it("reads a course page where each time is on the line below its day", () => {
    // Real OCR output for this layout, with the names changed.
    const draft = parseCourseText(`CMPE 499
Sample Topics: Image Analysis
> Course Information
Select a class option @ Selected Filters 1 option
Option Status, Session Class Meeting Dates Days and Times Room Instructor Seats,
1 Open / Enrolled Regular Academic Session Lecture - 3702 2027/01/04 - 2027/04/05 Tuesday JEFFERY RM126 Doe, Jane Open Seats 1 of 22
12:30PM to 1:30PM
Thursday JEFFERY RM126 Doe, Jane
11:30AM to 12:30PM
Friday JEFFERY RM126 Doe, Jane
1:30PM to 2:30PM`);

    expect(draft).toEqual({
      code: "CMPE 499",
      title: "Sample Topics: Image Analysis",
      meetings: [
        { day: "TUESDAY", startTime: "12:30", endTime: "13:30", location: "JEFFERY RM126" },
        { day: "THURSDAY", startTime: "11:30", endTime: "12:30", location: "JEFFERY RM126" },
        { day: "FRIDAY", startTime: "13:30", endTime: "14:30", location: "JEFFERY RM126" },
      ],
    });
  });

  it("finds a room that is on its own line or next to the time", () => {
    const rooms = (text: string) => parseCourseText(text).meetings.map((m) => m.location);
    expect(rooms("Tuesday\nSMITH RM204 Doe, Jane\n1:30PM to 2:30PM\nFriday\n9:30AM to 10:30AM")).toEqual(["SMITH RM204", ""]);
    expect(rooms("Tuesday\n1:30PM to 2:30PM SMITH RM204")).toEqual(["SMITH RM204"]);
  });

  it("reads several days that share one time", () => {
    const draft = parseCourseText("CS101 - Intro to Computing\nMoWeFr 10:00AM - 11:20AM Dupuis Hall 217");
    expect(draft).toMatchObject({ code: "CS 101", title: "Intro to Computing" });
    expect(draft.meetings.map((m) => m.day)).toEqual(["MONDAY", "WEDNESDAY", "FRIDAY"]);
    expect(draft.meetings[0]).toMatchObject({ startTime: "10:00", endTime: "11:20", location: "Dupuis Hall 217" });
    expect(times("Tue, Thu 14:00-15:30")).toEqual(["TUE 14:00-15:30", "THU 14:00-15:30"]);
  });

  it("handles noon, midnight and a missing AM or PM", () => {
    expect(times("Mon 12:00PM to 1:00PM")).toEqual(["MON 12:00-13:00"]);
    expect(times("Mon 12:15AM to 1:00AM")).toEqual(["MON 00:15-01:00"]);
    expect(times("Mon 1:00 - 2:30PM")).toEqual(["MON 13:00-14:30"]);
    expect(times("Mon 11:30 - 12:30PM")).toEqual(["MON 11:30-12:30"]);
  });

  it("does not list the same meeting twice", () => {
    expect(times("Mon 9:00-10:00\nMon 9:00-10:00")).toEqual(["MON 09:00-10:00"]);
  });

  it("returns an empty draft for unrelated text", () => {
    expect(parseCourseText("We met on Monday.\nNothing else here")).toEqual({ code: "", title: "", meetings: [] });
  });
});
