package api;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.ShortBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

import org.bytedeco.ffmpeg.global.avcodec;
import org.bytedeco.javacv.FFmpegFrameRecorder;
import org.bytedeco.javacv.Java2DFrameConverter;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Tests every route in {@link VideoController} plus {@code /api/health}.
 *
 * Runs against a separate test database and creates its own test videos in
 * {@code videos/}, which are deleted after the tests finish.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.datasource.url=jdbc:sqlite:target/test-jobs.db")
public class VideoControllerTest {

    private static final String TEST_VIDEO = "junit-test-video.mp4";
    private static final Path TEST_VIDEO_PATH = Path.of("videos", TEST_VIDEO);

    // a file with a video name that isn't actually a video
    private static final String FAKE_VIDEO = "junit-fake-video.mp4";
    private static final Path FAKE_VIDEO_PATH = Path.of("videos", FAKE_VIDEO);

    // the real test video again, under a .mov name, to check the content type
    private static final String MOV_VIDEO = "junit-test-video.mov";
    private static final Path MOV_VIDEO_PATH = Path.of("videos", MOV_VIDEO);

    // a media file with no video frames in it
    private static final String EMPTY_VIDEO = "junit-empty-video.mp4";
    private static final Path EMPTY_VIDEO_PATH = Path.of("videos", EMPTY_VIDEO);

    // things in videos/ that aren't videos and shouldn't be listed
    private static final Path NOT_A_VIDEO_PATH = Path.of("videos", "junit-notes.txt");
    private static final Path FOLDER_PATH = Path.of("videos", "junit-folder.mp4");

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JobRepository jobs;

    @Autowired
    private JobProgressTracker progress;

    /**
     * Writes a small real mp4 into {@code videos/} so the video and thumbnail routes have something
     * to read, plus a fake {@code .mp4} that isn't really a video.
     *
     * @throws Exception if the test files can't be written
     */
    @BeforeAll
    static void makeTestVideo() throws Exception {
        Files.createDirectories(TEST_VIDEO_PATH.getParent());
        int width = 64;
        int height = 48;
        try (FFmpegFrameRecorder recorder = new FFmpegFrameRecorder(TEST_VIDEO_PATH.toString(), width, height);
             Java2DFrameConverter converter = new Java2DFrameConverter()) {
            recorder.setFormat("mp4");
            recorder.setVideoCodec(avcodec.AV_CODEC_ID_MPEG4);
            recorder.setFrameRate(10);
            recorder.start();
            for (int i = 0; i < 5; i++) {
                BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
                Graphics2D g = image.createGraphics();
                g.setColor(Color.WHITE);
                g.fillRect(0, 0, width, height);
                g.dispose();
                recorder.record(converter.convert(image));
            }
            recorder.stop();
        }
        Files.writeString(FAKE_VIDEO_PATH, "not a real video");
        Files.copy(TEST_VIDEO_PATH, MOV_VIDEO_PATH, StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(NOT_A_VIDEO_PATH, "not a video");
        Files.createDirectories(FOLDER_PATH);

        // an audio-only .mp4: it opens fine as a media file but has no video frames
        try (FFmpegFrameRecorder recorder = new FFmpegFrameRecorder(EMPTY_VIDEO_PATH.toString(), 1)) {
            recorder.setFormat("mp4");
            recorder.setAudioCodec(avcodec.AV_CODEC_ID_AAC);
            recorder.setSampleRate(44100);
            recorder.start();
            recorder.recordSamples(ShortBuffer.wrap(new short[44100])); // one second of silence
            recorder.stop();
        }
    }

    /**
     * Deletes the test videos created in {@link #makeTestVideo()}.
     *
     * @throws Exception if a test file can't be deleted
     */
    @AfterAll
    static void deleteTestVideo() throws Exception {
        Files.deleteIfExists(TEST_VIDEO_PATH);
        Files.deleteIfExists(FAKE_VIDEO_PATH);
        Files.deleteIfExists(MOV_VIDEO_PATH);
        Files.deleteIfExists(EMPTY_VIDEO_PATH);
        Files.deleteIfExists(NOT_A_VIDEO_PATH);
        Files.deleteIfExists(FOLDER_PATH);
    }

    // GET /api/health

    /**
     * The health route returns 200 and the running message.
     */
    @Test
    void healthReturnsRunning() throws Exception {
        mvc.perform(get("/api/health"))
            .andExpect(status().isOk())
            .andExpect(content().string("Server is Running!"));
    }

    // GET /api/videos

    /**
     * The video list includes the test video.
     */
    @Test
    void getAllVideosIncludesTestVideo() throws Exception {
        mvc.perform(get("/api/videos"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", hasItem(TEST_VIDEO)));
    }

    @Test
    void getAllVideosLeavesOutOtherFilesAndFolders() throws Exception {
        mvc.perform(get("/api/videos"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$", not(hasItem("junit-notes.txt"))))
            .andExpect(jsonPath("$", not(hasItem("junit-folder.mp4"))));
    }

    // POST /api/videos

    private static MockMultipartFile upload(String fileName, byte[] bytes) {
        return new MockMultipartFile("file", fileName, "video/mp4", bytes);
    }

    /** No half-finished uploads are left in {@code videos/}. */
    private static void assertNoTempFiles() {
        assertEquals(0, Path.of("videos").toFile().list((dir, name) -> name.endsWith(".part")).length);
    }

    @Test
    void uploadVideoSavesAndListsIt() throws Exception {
        String name = "junit uploaded.mp4";
        byte[] bytes = Files.readAllBytes(TEST_VIDEO_PATH);
        try {
            mvc.perform(multipart("/api/videos").file(upload(name, bytes)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value(name));
            assertArrayEquals(bytes, Files.readAllBytes(Path.of("videos", name)));
            mvc.perform(get("/api/videos")).andExpect(jsonPath("$", hasItem(name)));
            assertNoTempFiles();
        } finally {
            Files.deleteIfExists(Path.of("videos", name));
        }
    }

    @Test
    void uploadVideoNeverReplacesAnExistingOne() throws Exception {
        mvc.perform(multipart("/api/videos").file(upload(FAKE_VIDEO, Files.readAllBytes(TEST_VIDEO_PATH))))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").isNotEmpty());
        assertEquals("not a real video", Files.readString(FAKE_VIDEO_PATH));
    }

    @Test
    void uploadVideoThatIsNotAVideoReturns422() throws Exception {
        for (byte[] bytes : new byte[][] {"not a video".getBytes(), {}, Files.readAllBytes(EMPTY_VIDEO_PATH)}) {
            mvc.perform(multipart("/api/videos").file(upload("junit-bad.mp4", bytes)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").value("junit-bad.mp4 can't be read as a video."));
        }
        assertFalse(Files.exists(Path.of("videos", "junit-bad.mp4")));
        assertNoTempFiles();
    }

    @Test
    void uploadVideoInvalidNameReturns400() throws Exception {
        for (String name : new String[] {"notes.txt", "../evil.mp4", "..\\evil.mp4", ""}) {
            mvc.perform(multipart("/api/videos").file(upload(name, new byte[] {1})))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid video file name: " + name));
        }
    }

    @Test
    void uploadVideoWithoutAFileReturns400() throws Exception {
        mvc.perform(multipart("/api/videos"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("No file was sent."));
    }

    // GET /api/video/{fileName}

    /**
     * An existing video is returned as {@code video/mp4}.
     */
    @Test
    void getVideoReturnsMp4() throws Exception {
        mvc.perform(get("/api/video/" + TEST_VIDEO))
            .andExpect(status().isOk())
            .andExpect(content().contentType("video/mp4"));
    }

    /**
     * A video that doesn't exist returns 404.
     */
    @Test
    void getVideoUnknownFileReturns404() throws Exception {
        mvc.perform(get("/api/video/does-not-exist.mp4"))
            .andExpect(status().isNotFound());
    }

    @Test
    void getVideoSendsContentTypeForExtension() throws Exception {
        mvc.perform(get("/api/video/" + MOV_VIDEO))
            .andExpect(status().isOk())
            .andExpect(content().contentType("video/quicktime"));
    }

    @Test
    void getVideoInvalidNameReturns400() throws Exception {
        for (String name : new String[] {"notes.txt", "..evil.mp4", "no-extension"}) {
            mvc.perform(get("/api/video/" + name))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid video file name: " + name));
        }
    }

    @Test
    void getVideoFolderReturns404() throws Exception {
        mvc.perform(get("/api/video/junit-folder.mp4"))
            .andExpect(status().isNotFound());
    }

    // GET /api/thumbnail/{fileName}

    /**
     * The thumbnail of a real video is returned as a JPEG.
     */
    @Test
    void getThumbnailReturnsJpeg() throws Exception {
        mvc.perform(get("/api/thumbnail/" + TEST_VIDEO))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.IMAGE_JPEG));
    }

    /**
     * The thumbnail of a video that doesn't exist returns 404.
     */
    @Test
    void getThumbnailUnknownFileReturns404() throws Exception {
        mvc.perform(get("/api/thumbnail/does-not-exist.mp4"))
            .andExpect(status().isNotFound());
    }

    /**
     * The thumbnail of a file that isn't a real video returns 500 with an error message.
     */
    @Test
    void getThumbnailInvalidNameReturns400() throws Exception {
        mvc.perform(get("/api/thumbnail/notes.txt"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void getThumbnailVideoWithNoFramesReturns422() throws Exception {
        mvc.perform(get("/api/thumbnail/" + EMPTY_VIDEO))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.error").value("Video has no frames to make a thumbnail from"));
    }

    @Test
    void getThumbnailNotAVideoReturns500() throws Exception {
        mvc.perform(get("/api/thumbnail/" + FAKE_VIDEO))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.error").value("Error generating thumbnail"));
    }

    // job progress for a real video

    /**
     * A running job has progress, based on how far its CSV has got through the video, until it finishes.
     */
    @Test
    void runningJobHasProgress() throws Exception {
        String id = UUID.randomUUID().toString();
        Path csv = Path.of("target", id + ".csv");
        // the test video is half a second long
        Files.writeString(csv, "0.0,1,1,TOP,0\n0.25,1,1,TOP,0\n");
        jobs.create(id, TEST_VIDEO, "FF0000", 100);
        progress.start(id, TEST_VIDEO_PATH.toFile(), csv.toFile(), "FF0000", 100);
        try {
            // the video is read in the background
            for (int i = 0; i < 100 && progress.find(id) == null; i++) {
                Thread.sleep(100);
            }
            for (String url : new String[] {"/api/process/" + id + "/status", "/api/jobs/" + id}) {
                mvc.perform(get(url))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.progress.percent").value(50))
                    .andExpect(jsonPath("$.progress.secondsRemaining").isNumber())
                    .andExpect(jsonPath("$.progress.jobsRunning").isNumber());
            }
            mvc.perform(get("/api/jobs"))
                .andExpect(jsonPath("$[?(@.id == '" + id + "')].progress.percent").value(50));

            progress.finish(id);
            jobs.updateStatus(id, JobStatus.DONE);
            mvc.perform(get("/api/jobs/" + id))
                .andExpect(jsonPath("$.progress").doesNotExist());
        } finally {
            progress.finish(id);
            Files.deleteIfExists(csv);
        }
    }

    // unknown routes

    /**
     * A route that doesn't exist returns 404.
     */
    @Test
    void unknownRouteReturns404() throws Exception {
        mvc.perform(get("/api/not-a-route"))
            .andExpect(status().isNotFound());
    }
}
