package api;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.bytedeco.javacv.FFmpegFrameGrabber;
import org.bytedeco.javacv.Java2DFrameConverter;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * REST routes for the videos stored in the server's {@code videos/} folder:
 * listing them, uploading a new one, streaming a video, and getting its first frame as a thumbnail.
 */
@RestController
public class VideoController {

/**
 * Streams a video file (supports seeking). Handles {@code GET /api/video/{fileName}}.
 *
 * @param fileName the name of a video file in the {@code videos/} folder
 * @return 200 with the video, sent with the content type for its extension
 *         (e.g. {@code video/mp4}, {@code video/quicktime}), 400 if the file name is invalid,
 *         or 404 if the file doesn't exist
 */
@GetMapping("/api/video/{fileName}")
 public ResponseEntity<Resource> getVideo(@PathVariable String fileName){
    File file = InputValidator.requireVideoFile(fileName);
    if(!file.isFile()){
        return ResponseEntity.notFound().build();
    }
    Resource video = new FileSystemResource(file);
    return ResponseEntity.ok()
    .contentType(MediaType.parseMediaType(InputValidator.videoContentType(fileName)))
    .body(video);
 }

/**
 * Lists the video files in the {@code videos/} folder. Handles {@code GET /api/videos}.
 * Folders and files without a video extension (like {@code .DS_Store}) are left out.
 *
 * @return 200 with a JSON array of file names, or 500 with an error message if the folder can't be read
 */
  @GetMapping("/api/videos")
public ResponseEntity<?> getAllVideos(){
    File[] files = new File(InputValidator.VIDEO_DIR).listFiles();
    if (files == null) {
        return ResponseEntity.internalServerError()
            .body(Map.of("error", "Error reading video directory"));
    }
    List<String> names = new ArrayList<>();
    for (File file : files) {
        if (file.isFile() && InputValidator.isValidVideoName(file.getName())) {
            names.add(file.getName());
        }
    }
    return ResponseEntity.ok(names);
}

/**
 * Saves an uploaded video in the {@code videos/} folder. Handles {@code POST /api/videos}.
 * An existing video is never replaced, because past jobs still use it.
 *
 * @param upload the video, sent as the form field {@code file}
 * @return 201 with the {@code fileName}, 400 if the file or its name is invalid, 409 if there's
 *         already a video with that name, 422 if it can't be read as a video, or 500 if it can't be saved
 */
@PostMapping("/api/videos")
public ResponseEntity<?> uploadVideo(@RequestParam("file") MultipartFile upload){
    String fileName = upload.getOriginalFilename();
    Path target;
    try {
        target = InputValidator.requireVideoFile(fileName).toPath();
    } catch (InvalidPathException e) {
        // a character this computer doesn't allow in file names, like ':' on Windows
        throw new InvalidInputException("Invalid video file name: " + fileName);
    }
    if (Files.exists(target)) {
        return alreadyExists(fileName);
    }

    // saved under a temporary name first, so the video isn't listed until it's complete and checked
    Path temp = target.resolveSibling("upload-" + UUID.randomUUID() + ".part");
    try {
        Files.createDirectories(target.getParent());
        upload.transferTo(temp.toFile());
        if (!hasVideoFrames(temp.toFile())) {
            return ResponseEntity.unprocessableEntity()
                .body(Map.of("error", fileName + " can't be read as a video."));
        }
        // fails instead of replacing a video with the same name
        Files.move(temp, target);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("fileName", fileName));
    } catch (FileAlreadyExistsException e) {
        return alreadyExists(fileName);
    } catch (IOException e) {
        return ResponseEntity.internalServerError()
            .body(Map.of("error", "Error saving the video"));
    } finally {
        // already gone if the upload worked
        temp.toFile().delete();
    }
}

private static ResponseEntity<?> alreadyExists(String fileName) {
    return ResponseEntity.status(HttpStatus.CONFLICT)
        .body(Map.of("error", "There is already a video named " + fileName + ". Rename the file and try again."));
}

/** True if at least one frame can be read from the file. */
private static boolean hasVideoFrames(File file) {
    try (FFmpegFrameGrabber grabber = new FFmpegFrameGrabber(file)) {
        grabber.start();
        return grabber.grabImage() != null;
    } catch (IOException e) {
        return false;
    }
}

/**
 * Returns the first frame of a video as a JPEG. Handles {@code GET /api/thumbnail/{fileName}}.
 *
 * @param fileName the name of a video file in the {@code videos/} folder
 * @return 200 with the frame as {@code image/jpeg}, 400 if the file name is invalid,
 *         404 if the file doesn't exist, 422 if the file has no video frames,
 *         or 500 with an error message if the file can't be read as a video
 */
@GetMapping("/api/thumbnail/{fileName}")
public ResponseEntity<?> getThumbnail(@PathVariable String fileName){
    // a bad file name throws InvalidInputException, which ApiExceptionHandler turns into a 400
    File file = InputValidator.requireVideoFile(fileName);
    if (!file.isFile()) {
        return ResponseEntity.notFound().build();
    }
    // try-with-resources closes the grabber and converter when we're done
    try (FFmpegFrameGrabber grabber = new FFmpegFrameGrabber(file);
         Java2DFrameConverter converter = new Java2DFrameConverter()) {
        grabber.start();
        BufferedImage image = converter.convert(grabber.grabImage());
        // grabImage() returns null when there's no frame to read (e.g. an audio-only file)
        if (image == null) {
            return ResponseEntity.unprocessableEntity()
                .body(Map.of("error", "Video has no frames to make a thumbnail from"));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", out);
        // send the jpg bytes back so the frontend can use the url as an <img> src
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(out.toByteArray());
    } catch (IOException e) {
        // the file couldn't be opened or read as a video
        return ResponseEntity.internalServerError()
                .body(Map.of("error", "Error generating thumbnail"));
    }
}
}
