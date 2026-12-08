# Centroid Finder

Track the cue ball through a pool or snooker video, or any object with a distinct color (like a salamander) in other videos. Pick a video, choose the cue ball's color while watching a live black-and-white preview of the first frame, then process the whole video. The results page shows the ball's path over the video, how much of the time it spent in each half of the table, and how many times it hit another ball.

![Results page in the pool theme](docs/screenshots/results.png)

The project has four parts:

| Folder | What it is |
| --- | --- |
| [`pool-track-process/`](pool-track-process/) | Java pool tracker, which the server runs for each job. It adds the table filter, table halves and hit counter to the code in `processor/`. Builds to `pooltracker.jar`. |
| [`processor/`](processor/) | The original Java video processor. Reads every frame with JavaCV, binarizes it against the target color, and finds connected groups with DFS. The pool tracker compiles this code in, so both folders are needed. |
| [`server/`](server/) | Spring Boot API (port 8080). Lists videos, serves thumbnails and video files, runs the pool tracker as a background job, and saves job status in SQLite. |
| [`centroid-webpage/`](centroid-webpage/) | React + TypeScript frontend (Vite). Video Chooser, live preview and tuning, job tracking, results and job history. |

The original single-image version is [`ImageSummaryApp`](processor/src/main/java/ImageSummaryApp.java), with sample images in `processor/sampleInput/` and `processor/sampleOutput/`. The original course instructions are in [`docs/assignment-instructions.md`](docs/assignment-instructions.md).

## How the pool tracker works

For every frame, the tracker:

1. **Finds the pixels close to the cue ball's color** (within the threshold).
2. **Ignores anything that isn't on the table.** A pixel only counts if there's green felt within 40 pixels on all four sides. This removes the scoreboard, TV logos, pockets and players ([`FeltFilter`](pool-track-process/src/main/java/FeltFilter.java)).
3. **Takes the center of the largest group** as the cue ball's position.
4. **Works out which half of the table it's in.** The middle line is found from the shape of the felt in the first frame, allowing for the camera's angle ([`TableHalves`](pool-track-process/src/main/java/TableHalves.java)).
5. **Counts hits.** A hit is when the fast-moving cue ball suddenly turns or slows down next to another ball, away from the cushions ([`CollisionCounter`](pool-track-process/src/main/java/CollisionCounter.java)).

Each frame becomes one CSV row, `seconds,x,y,side,hits` (the file has no header row):

```
0.0,416,164,TOP,0
```

`side` is `TOP`, `BOTTOM` or `UNKNOWN`, and `hits` is the total so far. When the ball isn't found, the position is `-1,-1` and the side is `UNKNOWN`.

### Videos without a pool table

If less than 10% of the first frame is green felt, the tracker skips steps 2, 4 and 5 and follows the color anywhere in the frame, like the original version did for the salamander video. The CSV rows are then just `seconds,x,y`. The preview page uses the same rule.

### Limitations

- The table must have **green felt**. Blue or red tables aren't recognized.
- The **first frame must show the table**. If the video starts with something else, it's treated as a video without a table.
- The **camera must stay still**, because the table is only measured in the first frame.
- **Very fast shots can be missed.** If the ball moves more than 50 pixels between frames, it's recorded as not found for up to 15 frames, and hits during that gap aren't counted.

## Frontend features

| Requirement | Where |
| --- | --- |
| **Video Chooser** at `/videos`: lists videos from `GET /api/videos`, each linking to its preview | [`pages/VideoChooser.tsx`](centroid-webpage/src/pages/VideoChooser.tsx) |
| **Thumbnail preview** at `/preview/:filename`: first frame from `GET /api/thumbnail/{filename}`, side by side with a binarized version | [`pages/Preview.tsx`](centroid-webpage/src/pages/Preview.tsx), [`components/FramePreview.tsx`](centroid-webpage/src/components/FramePreview.tsx) |
| **Live tuning**: a threshold slider and color picker that update the binarized image in real time, with a dot at the largest group's centroid | [`components/SettingsPanel.tsx`](centroid-webpage/src/components/SettingsPanel.tsx) |
| **Java logic re-implemented in JavaScript** | [`lib/centroid.ts`](centroid-webpage/src/lib/centroid.ts), [`lib/felt.ts`](centroid-webpage/src/lib/felt.ts) |
| **"Process Video with These Settings"**: sends `POST /api/process/{filename}?targetColor=<hex>&threshold=<int>` | [`components/JobPanel.tsx`](centroid-webpage/src/components/JobPanel.tsx) |
| **Job status**: checks `GET /api/process/{jobId}/status` every 2 seconds, then links to the CSV | [`hooks/useJobStatus.ts`](centroid-webpage/src/hooks/useJobStatus.ts) |
| **Higher-order component**: `withData` handles fetching, loading, errors, retry and polling | [`hoc/withData.tsx`](centroid-webpage/src/hoc/withData.tsx) |
| **Mock data** for working without the backend | [`mock/`](centroid-webpage/src/mock/) |
| **Automated tests**: 127 frontend tests (Vitest + React Testing Library), plus JUnit tests for the processor and server | `*.test.ts(x)` files, [`processor/src/test/`](processor/src/test/java/), [`server/src/test/`](server/src/test/java/api/) |

### Unique features

- **Upload videos** from the Videos page, with a progress bar and a Cancel button. The server checks that the file really is a video, and never replaces one with the same name. `.mp4`, `.mov`, `.avi`, `.mkv` and `.webm` files up to 2 GB work.
- **Results page with the tracked path drawn over the video** (`/jobs/:jobId`). The video plays with the whole path and the current centroid drawn on top. A chart of x and y over time marks the frames with no match; click it to jump the video to that moment. There's also a CSV preview and a summary: frames, % tracked, % of time in each half of the table, and ball hits.
- **Pool theme**: a switch in the header changes the site to green felt with a wooden rail. The centroid dot becomes an outline, so you can see the ball inside it. Your choice is remembered.
- **Job history** (`/jobs`): every run saved in the server's SQLite database, with status filters. It refreshes itself while a job is still processing. Any job can be deleted, after an "Are you sure?" pop-up; deleting a running job stops it.
- **Progress bar with time left**: shows how much of the video is done. The first estimate uses the video's file size, length and frame size, how many pixels match the color and threshold, and how many videos are being processed at once. After about 10 seconds it switches to the job's measured speed.
- **Live view**: click **Watch live** while a job runs to see the video about a second behind the tracker, at the tracker's speed, with its real results drawn on top.
- **Play the video while tuning**: on the preview page, play or drag through the video to check the color and threshold on later frames. Browsers show slightly different colors than Java, so the frames are corrected to match ([`lib/colorMatch.ts`](centroid-webpage/src/lib/colorMatch.ts)).
- **Pick the color from the frame**: click the cue ball in the first frame to use its exact color (the average of the 5×5 pixels under the cursor).
- **Suggested colors**: the swatches are the most common distinct colors in the first frame.
- **Hints**: the preview warns when nothing matches, when too much of the frame matches, or when there's a lot of noise.
- **"Run again with new settings"**: opens the preview with a past job's settings already filled in.

## The Java logic in JavaScript

[`centroid-webpage/src/lib/centroid.ts`](centroid-webpage/src/lib/centroid.ts) and [`felt.ts`](centroid-webpage/src/lib/felt.ts) repeat the Java logic, so the preview shows what the tracker will see:

| Java | JavaScript |
| --- | --- |
| `EuclideanColorDistance.distance` | `euclideanDistance` |
| `DistanceImageBinarizer.toBinaryArray`: white when `threshold > distance` | `binarize` |
| `DfsBinaryGroupFinder.findConnectedGroups`: iterative DFS, 4-connected, integer-average centroid | `findConnectedGroups` |
| `Group.compareTo` (sorted largest first: size, then x, then y) | `compareGroupsDescending` |
| `CentroidTracker.findLargestCentroid`: `(-1, -1)` when nothing matched | `findLargestCentroid` |
| `FeltFilter.hasTable`: is there a pool table in the first frame? | `hasTable` |
| `FeltFilter.isFelt`, `FeltFilter.keepOnlyFelt`: keep only pixels on the table | `isFelt`, `keepOnlyFelt` |

The only difference is the data shape: the browser gives pixels as one flat array (`index = y * width + x`) rather than `int[][]`. [`centroid.test.ts`](centroid-webpage/src/lib/centroid.test.ts) repeats the JUnit test cases with the same expected values.

As a check: for a snooker clip with target `F0FBC6` and threshold `60`, the browser preview puts the largest centroid at **(416, 164)**. That's exactly the first row of the CSV the Java tracker wrote (`0.0,416,164,TOP,0`).

## Setup

You need:
- Java 17 or newer and [Maven](https://maven.apache.org/), for the processor and server
- [Node.js](https://nodejs.org/) 20 or newer, for the frontend
- [Git Bash](https://git-scm.com/downloads) on Windows (the commands below are Git Bash / bash)

```bash
git clone https://github.com/SamuelM007/centroid-finder.git
cd centroid-finder
```

### 1. Build the pool tracker (once)

```bash
cd pool-track-process
mvn package
cd ..
```

This creates `pool-track-process/target/pooltracker.jar`, which the server runs for each job. Build it again whenever the code in `pool-track-process/` or `processor/` changes.

### 2. Start the server

Videos are saved in `server/videos/`, which isn't in git. Add your own with the **Upload video** button once the site is running, or copy them in:

```bash
mkdir -p server/videos
cp /path/to/snooker.mp4 server/videos/
```

Then start the server. Run it from inside `server/`, because it finds `videos/`, `metadata/` and the tracker jar relative to that folder:

```bash
cd server
mvn spring-boot:run
```

It runs at http://localhost:8080. Job outputs are saved in `server/metadata/`, and job status in `server/jobs.db`.

### 3. Start the frontend

In a second Git Bash window:

```bash
cd centroid-webpage
npm install
npm run dev
```

Open http://localhost:5173. Vite forwards every `/api` request to `http://localhost:8080`. If the server runs somewhere else, set `BACKEND_URL`:

```bash
BACKEND_URL=http://localhost:8081 npm run dev
```

### Start the server and frontend together

After building the pool tracker, one command replaces steps 2 and 3:

```bash
cd centroid-webpage
npm install   # first time only
npm start
```

Then open http://localhost:5173. Press Ctrl+C to stop both.

The frontend waits for the server, so it takes about 10 seconds to open. If you see `http proxy error` in the terminal, the server isn't running.

### Track a video

1. On the Videos page, click **Upload video** if your video isn't there yet.
2. Open the video and click the cue ball in the first frame to pick its color. If that doesn't work well, try `F0FBC6` with a threshold of `60`.
3. Adjust the threshold until the marker in the black-and-white image is on the cue ball. Click **Play video** to check that it stays there.
4. Click **Process Video with These Settings**, then click **Watch live**, or open the results when it's done.

### Frontend without the server (mock data)

```bash
cd centroid-webpage
npm run dev:mock
```

A "Mock data" badge shows in the header. The mock backend ([`src/mock/mockApi.ts`](centroid-webpage/src/mock/mockApi.ts)) keeps jobs in memory: a new job shows "processing" for 4 seconds, then finishes with a real CSV the original processor made for the salamander video. To see the video play on the results page, copy the salamander video to `centroid-webpage/public/mock/ensantina.mp4`.

The mock data is the original salamander video, so the results page doesn't show table halves or ball hits.

## Testing

**Frontend**:

```bash
cd centroid-webpage
npm test
```

The tests use [Vitest](https://vitest.dev/) and [React Testing Library](https://testing-library.com/docs/react-testing-library/intro/) in a simulated browser (jsdom). Network calls are replaced with a fake `fetch` ([`src/test/fetchMock.ts`](centroid-webpage/src/test/fetchMock.ts)), so the server doesn't need to be running.

| Test file | Covers |
| --- | --- |
| `lib/centroid.test.ts` | The Java port: color distance, binarizing (strict `>`), connectivity, centroids, ordering, `(-1, -1)` |
| `lib/felt.test.ts` | Recognizing a pool table, and ignoring anything that isn't on it |
| `lib/csv.test.ts`, `lib/palette.test.ts`, `lib/format.test.ts` | CSV parsing, gaps and summary numbers, suggested colors, date and time formatting |
| `lib/pixels.test.ts`, `lib/previewHint.test.ts`, `lib/settings.test.ts` | Color picking from the frame, the preview hints, reading settings from the URL |
| `hoc/withData.test.tsx` | The HOC: loading, data, error + Retry, polling |
| `pages/VideoChooser.test.tsx` | Video list, links to `/preview/...`, statuses, filtering, error state |
| `components/VideoUpload.test.tsx` | Upload progress, canceling, refused files, server errors |
| `components/SettingsPanel.test.tsx` | Slider, hex field, color picker, swatches |
| `components/JobPanel.test.tsx` | The POST URL and settings, status polling, CSV link, failures |
| `pages/Jobs.test.tsx` | Job table, status filters, deleting a job |
| `pages/JobResults.test.tsx`, `components/JobStepper.test.tsx` | Results page: summary, CSV preview, links, processing / error / not found states, progress steps |
| `components/ThemeSwitch.test.tsx`, `hooks/useTheme.test.tsx` | Switching themes and remembering the choice |
| `App.test.tsx` | Routes: `/` → `/videos`, `/preview/:filename`, settings from the URL, 404 |
| `mock/mockApi.test.ts` | The mock backend's job lifecycle |

**Original processor** (JUnit; the pool tracker's own classes don't have tests yet):

```bash
cd processor
mvn test
```

**Server** (JUnit + Spring MockMvc):

```bash
cd server
mvn test
```

The server tests call every API route, including the error cases (missing params, unknown files and job IDs, results that aren't ready). They use their own database (`target/test-jobs.db`) and create and delete their own test videos in `videos/`, so your real jobs and videos aren't touched.

| Test file | Covers |
| --- | --- |
| `VideoControllerTest.java` | `/api/health`, `/api/videos` (list and upload), `/api/video/{fileName}`, `/api/thumbnail/{fileName}`, unknown routes |
| `JobProgressTrackerTest.java` | Time estimates, and reading a CSV while it's being written |
| `JobControllerTest.java` | `/api/process/{fileName}`, `/api/process/{jobId}/status`, `/api/jobs`, `/api/jobs/{jobId}`, `/api/result/{jobId}` |

Both the processor and server tests run on every pull request to `main` (see [`.github/workflows/run-tests.yml`](.github/workflows/run-tests.yml)).

### Frontend scripts

| Command (in `centroid-webpage/`) | What it does |
| --- | --- |
| `npm start` | Runs the server and the frontend together |
| `npm run build:processor` | Builds `pooltracker.jar` |
| `npm run server` | Runs only the server |
| `npm run dev` | Dev server using the real backend |
| `npm run dev:mock` | Dev server using mock data |
| `npm test` | Runs all tests once |
| `npm run test:watch` | Re-runs tests as files change |
| `npm run lint` | ESLint |
| `npm run build` | Type-checks and builds to `dist/` |

## API

| Endpoint | Returns |
| --- | --- |
| `GET /api/health` | `Server is Running!` |
| `GET /api/videos` | `["snooker.mp4", ...]` |
| `POST /api/videos` (form field `file`) | `201 {"fileName": "..."}`. `409` if the name is taken, `422` if it isn't a readable video |
| `GET /api/thumbnail/{filename}` | First frame as a JPEG |
| `GET /api/video/{filename}` | The video file (supports seeking) |
| `POST /api/process/{filename}?targetColor=RRGGBB&threshold=N` | `202 {"jobId": "..."}` |
| `GET /api/process/{jobId}/status` | `{"status": "processing" \| "done" \| "error", "result": "/api/result/{jobId}"}`. While processing, also `"progress": {"percent", "secondsRemaining", "jobsRunning"}` |
| `GET /api/process/{jobId}/rows?from=N` | The CSV rows written so far, skipping the first `N` characters |
| `GET /api/result/{jobId}` | The CSV, `seconds,x,y,side,hits` per frame (`seconds,x,y` without a pool table) |
| `GET /api/jobs` | Every job, newest first: `id, fileName, targetColor, threshold, status, createdAt`, plus `progress` while processing |
| `GET /api/jobs/{jobId}` | One job |
| `DELETE /api/jobs/{jobId}` | `204`. Deletes the job and its CSV (not the video), and stops it if it's running |

## Project structure

```
pool-track-process/   Java pool tracker: FeltFilter, TableHalves, CollisionCounter -> pooltracker.jar
processor/            original Java video processor (JavaCV), used by the pool tracker
server/
  src/main/java/api/  ApiApplication, JobController, VideoController, JobRepository (SQLite),
                      InputValidator, ApiExceptionHandler, JobProgressTracker, ProcessingEstimate, LiveCsv
  src/test/java/api/  MockMvc and validator tests
  videos/             input videos (not in git)
  metadata/           job output CSVs
centroid-webpage/
  src/
    api/              types, the real API client, and the switch between real and mock
    mock/             mock videos, jobs and a mock API
    lib/              centroid.ts and felt.ts (Java ports), plus plain helper functions: csv,
                      drawing, pixels, palette, previewHint, settings, color, format, theme,
                      colorMatch, livePlayback
    hoc/              withData higher-order component
    hooks/            useJobStatus, useJob (poll a job), useTrackCsv (load a job's CSV),
                      useTheme, useLiveRows, usePreviewVideo
    components/       shared: Header, ThemeSwitch, VideoCard, VideoUpload, StatusPill, StatusFilter, ColorChip,
                              ProgressBar, ConfirmDialog, DeleteJobDialog
                      preview page: FramePreview, FrameStats, SettingsPanel, JobPanel
                      results page: JobHeader, JobStepper, LiveView, TrackedVideo, ResultSummary,
                                    PositionChartCard, PositionChart, CsvPreview
    pages/            VideoChooser, Preview, Jobs, JobResults
  public/mock/        mock thumbnail and CSV
docs/screenshots/     the screenshots below
```

## Screenshots

**Results** (`/jobs/:jobId`) in the pool theme: tracked path, the cue ball outlined, and the summary

![Results page in the pool theme](docs/screenshots/results.png)

**Results** in the default theme

![Results page in the default theme](docs/screenshots/results-default.png)

**Preview and processing** (`/preview/:filename`): the first frame, its binarized version with the cue ball marked, and the settings

![Preview page](docs/screenshots/preview.png)

**Video Chooser** (`/videos`)

![Video Chooser](docs/screenshots/videos.png)

**Job history** (`/jobs`)

![Jobs page](docs/screenshots/jobs.png)
