package com.revisia.course;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.revisia.auth.AuthUser;
import com.revisia.auth.UserRepository;
import com.revisia.common.ApiException;

@RestController
@RequestMapping("/courses")
public class CourseController {

    private static final Logger log = LoggerFactory.getLogger(CourseController.class);

    private final CourseRepository courses;
    private final UserRepository users;
    private final PdfTextExtractor extractor;

    public CourseController(CourseRepository courses, UserRepository users, PdfTextExtractor extractor) {
        this.courses = courses;
        this.users = users;
        this.extractor = extractor;
    }

    public record CourseDto(Long id, Long teacherId, String title, String difficulty,
                            int contentLength, String content) {
        static CourseDto of(Course c, boolean withContent) {
            String content = c.getContent() == null ? "" : c.getContent();
            return new CourseDto(c.getId(), c.getTeacherId(), c.getTitle(), c.getDifficulty(),
                    content.length(), withContent ? content : null);
        }
    }

    /** Import d'un cours PDF (multipart : file, title optionnel, difficulty optionnelle). */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public CourseDto upload(@RequestParam("file") MultipartFile file,
                            @RequestParam(value = "title", required = false) String title,
                            @RequestParam(value = "difficulty", required = false) String difficulty) throws IOException {
        AuthUser me = AuthUser.current();
        if (file == null || file.isEmpty()) {
            throw ApiException.badRequest("Fichier PDF manquant ou vide");
        }
        String name = file.getOriginalFilename() == null ? "cours.pdf" : file.getOriginalFilename();
        if (!name.toLowerCase().endsWith(".pdf")) {
            throw ApiException.badRequest("Seuls les fichiers .pdf sont acceptés");
        }
        String text = extractor.extract(file.getBytes());
        String finalTitle = (title == null || title.isBlank()) ? name.substring(0, name.length() - 4) : title.trim();
        if (finalTitle.length() > 255) {
            finalTitle = finalTitle.substring(0, 255);
        }
        String finalDifficulty = (difficulty == null || difficulty.isBlank()) ? "MOYEN" : difficulty.trim().toUpperCase();

        Course saved = courses.save(new Course(users.getReferenceById(me.id()), finalTitle, text, finalDifficulty));
        log.info("Cours {} importé par l'enseignant {} ({} caractères extraits)", saved.getId(), me.id(), text.length());
        return CourseDto.of(saved, false);
    }

    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public CourseDto get(@PathVariable Long id) {
        Course course = courses.findById(id).orElseThrow(() -> ApiException.notFound("Cours introuvable"));
        if (!course.getTeacherId().equals(AuthUser.current().id())) {
            throw ApiException.forbidden("Ce cours appartient à un autre enseignant");
        }
        return CourseDto.of(course, true);
    }
}
