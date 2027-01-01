# StudyMate
Offline study, exam and tuition manager. Data stays on the phone. Back up from **More**, choosing Google Drive if wanted.

## Question JSON (schema_version 1.0)
Sample: `src/main/assets/template.json` (also the **Template** button in Question Bank).

- `collection` gives defaults for `class`, `subject`, `chapter`, `source`, `board`, `year`.
- `type` is `MCQ`, `SQ` or `CQ`.
- MCQ: `options` (2 or more, each `label`, `text`, `is_correct`), `marks`, optional `answer_mode`, `negative_marks`.
- SQ: `question`, `model_answer`, `marks`.
- CQ: `stimulus` and four `subparts` labelled ক খ গ ঘ, each with `question`, `marks`, `model_answer`.
- Optional: `id`, `explanation`, `difficulty` (EASY, MEDIUM, HARD).

## Prompt for an AI tool
"Convert these questions to JSON exactly like the attached template. Return only JSON and do not invent answers; list any you are unsure of separately."

## Tests
`gradle testDebugUnitTest`
