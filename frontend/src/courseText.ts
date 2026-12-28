import { DAYS, type Day } from "./api";

export interface Meeting {
  day: Day;
  startTime: string; // "HH:mm"
  endTime: string;
  location: string;
}

export interface CourseDraft {
  code: string;
  title: string;
  meetings: Meeting[];
}

const CODE = /\b([A-Z]{2,5})\s?-?\s?(\d{3,4}[A-Z]?)\b/;
const DAY_NAME = String.raw`\b(?:mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)\b`;
/** Forms like "MoWeFr 10:00". Must be followed by a digit, so that ordinary words do not match. */
const DAY_PAIRS = String.raw`\b(?:mo|tu|we|th|fr|sa|su)+(?=\s+\d)`;
const TIME = String.raw`(\d{1,2}):(\d{2})\s*(?:([ap])\.?m?\.?)?`;
const TIME_RANGE = String.raw`${TIME}\s*(?:to|-|–|—)\s*${TIME}`;
const ROOM = /[A-Z][\w']*(?:\s+[A-Z][\w']*)*?\s*(?:RM|Rm|Room)?\s*\d+[A-Z]?\b/;

/**
 * Finds a course in text read from a screenshot. Goes through the text in order and gives each time range the
 * days named just before it. That covers "Tuesday / 12:30PM to 1:30PM" and also "MoWe 10:00AM - 11:20AM".
 * The result is only a draft: OCR makes mistakes, so the user checks it before it is used.
 */
export function parseCourseText(text: string): CourseDraft {
  const lines = text.split("\n").map((line) => line.trim());
  const codeLine = lines.findIndex((line) => CODE.test(line));
  const code = lines[codeLine]?.match(CODE);

  const meetings: Meeting[] = [];
  let days: Day[] = [];
  let location = "";
  let daysUsed = false;

  for (const line of lines) {
    // A room centered in its table cell is read as its own line, between the day and the time.
    if (days.length > 0 && !daysUsed && !location) location = findRoom(line);

    for (const match of line.matchAll(new RegExp(`${TIME_RANGE}|${DAY_NAME}|${DAY_PAIRS}`, "gi"))) {
      if (match[1] === undefined) {
        if (daysUsed) {
          days = [];
          daysUsed = false;
        }
        days.push(...toDays(match[0]));
        location = findRoom(line);
        continue;
      }
      const times = toTimes(match);
      if (!times) continue;
      for (const day of days) {
        const meeting = { day, ...times, location };
        if (!meetings.some((m) => JSON.stringify(m) === JSON.stringify(meeting))) meetings.push(meeting);
      }
      daysUsed = true;
    }
  }

  return { code: code ? `${code[1]} ${code[2]}` : "", title: findTitle(lines, codeLine), meetings };
}

function toDays(text: string): Day[] {
  const lower = text.toLowerCase();
  const whole = DAYS.find((day) => lower.length >= 3 && day.toLowerCase().startsWith(lower.slice(0, 3)));
  if (whole) return [whole];
  return (lower.match(/../g) ?? []).flatMap((pair) => DAYS.find((day) => day.toLowerCase().startsWith(pair)) ?? []);
}

function toTimes(match: RegExpMatchArray): { startTime: string; endTime: string } | null {
  const [, startHour, startMinute, startHalf, endHour, endMinute, endHalf] = match;
  const end = to24Hour(endHour, endMinute, endHalf);
  let start = to24Hour(startHour, startMinute, startHalf ?? endHalf);
  // "11:30 - 12:30PM" starts in the morning, even though only the end says so.
  if (start && end && !startHalf && endHalf && start > end) start = to24Hour(startHour, startMinute, "a");
  return start && end ? { startTime: start, endTime: end } : null;
}

function to24Hour(hourText = "", minuteText = "", half?: string): string | null {
  let hour = Number(hourText);
  if (half) hour = (hour % 12) + (half.toLowerCase() === "p" ? 12 : 0);
  if (hour > 23 || Number(minuteText) > 59) return null;
  return `${String(hour).padStart(2, "0")}:${minuteText}`;
}

function findRoom(line: string): string {
  const firstDay = line.search(new RegExp(`${DAY_NAME}|${DAY_PAIRS}`, "i"));
  const afterDaysAndTimes = line
    .slice(Math.max(0, firstDay))
    .replace(new RegExp(`${TIME_RANGE}|${DAY_NAME}|${DAY_PAIRS}`, "gi"), " ");
  const room = afterDaysAndTimes.match(ROOM)?.[0].replace(/\s+/g, " ") ?? "";
  return room.startsWith("Open Seats") ? "" : room;
}

/** The rest of the line with the course code, or else the next line that has any text. */
function findTitle(lines: string[], codeLine: number): string {
  if (codeLine < 0) return "";
  const rest = lines[codeLine]!.replace(CODE, "").replace(/^[\s:–—-]+/, "");
  const title = rest || lines.slice(codeLine + 1).find((line) => line !== "") || "";
  return title.slice(0, 200);
}
