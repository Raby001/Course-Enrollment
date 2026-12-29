package enroll_management.enroll_management.services.admin;

import enroll_management.enroll_management.Entities.Course;
import enroll_management.enroll_management.Entities.Enrollment;
import enroll_management.enroll_management.Entities.Schedule;
import enroll_management.enroll_management.Entities.User;
import enroll_management.enroll_management.dto.admin.EnrollmentCreateDto;
import enroll_management.enroll_management.dto.admin.EnrollmentDto;
import enroll_management.enroll_management.enums.EnrollmentStatus;
import enroll_management.enroll_management.enums.ScheduleStatus;
import enroll_management.enroll_management.exception.ResourceNotFoundException;
import enroll_management.enroll_management.repositories.CourseRepository;
import enroll_management.enroll_management.repositories.EnrollmentRepository;
import enroll_management.enroll_management.repositories.ScheduleRepository;
import enroll_management.enroll_management.repositories.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class EnrollmentService {

    @Autowired
    private EnrollmentRepository enrollmentRepository;

    @Autowired
    private CourseRepository courseRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ScheduleRepository scheduleRepository;



    // =========================
    // READ OPERATIONS
    // =========================

    // ADMIN: view all enrollments
    public List<EnrollmentDto> getAllEnrollments() {
        return enrollmentRepository.findAll()
                .stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    // ADMIN: view enrollments of any student
    public List<EnrollmentDto> getEnrollmentsByStudentId(Long studentId) {
        return enrollmentRepository.findByStudentId(studentId)
                .stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    // STUDENT: view own enrollments
    public List<EnrollmentDto> getMyEnrollments(Authentication authentication) {
        User student = getLoggedInUser(authentication);

        return enrollmentRepository.findByStudentId(student.getId())
                .stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    // ADMIN: get enrollment by ID
    public EnrollmentDto getEnrollmentById(Long id) {
        Enrollment enrollment = enrollmentRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Enrollment", "id", id));
        return convertToDto(enrollment);
    }

    // =========================
    // CREATE ENROLLMENT
    // =========================
    @Transactional
    public EnrollmentDto createEnrollment(EnrollmentCreateDto dto,
                                        Authentication authentication) {

        boolean isAdmin = hasRole(authentication, "ROLE_ADMIN");
        User student;

        // =========================
        // DETERMINE STUDENT
        // =========================
        if (!isAdmin) {
            student = getLoggedInUser(authentication);
        } else {
            student = userRepository.findById(dto.getStudentId())
                    .orElseThrow(() ->
                            new ResourceNotFoundException("User", "id", dto.getStudentId()));
        }

        Course course = courseRepository.findById(dto.getCourseId())
                .orElseThrow(() ->
                        new ResourceNotFoundException("Course", "id", dto.getCourseId()));

        // =========================
        // BUSINESS RULE 1: DUPLICATE
        // =========================
        if (enrollmentRepository.existsByStudentIdAndCourseId(
                student.getId(), course.getId())) {

            throw new IllegalStateException(
                    "Student is already enrolled in this course.");
        }

        // =========================
        // BUSINESS RULE 2: CAPACITY
        // =========================
        long enrolledCount =
                enrollmentRepository.countByCourseIdAndStatus(
                        course.getId(), EnrollmentStatus.ENROLLED);

        if (enrolledCount >= course.getMaxCapacity()) {
            throw new IllegalStateException(
                    "Course '" + course.getCourseName() + "' is already full.");
        }

        // =========================
        // BUSINESS RULE 3: SCHEDULE CONFLICT
        // =========================
        validateStudentScheduleConflict(student, course);

        // =========================
        // CREATE ENROLLMENT
        // =========================
        Enrollment enrollment = new Enrollment();
        enrollment.setStudent(student);
        enrollment.setCourse(course);
        enrollment.setStatus(EnrollmentStatus.ENROLLED);
        enrollment.setEnrollmentDate(LocalDateTime.now());

        Enrollment savedEnrollment = enrollmentRepository.save(enrollment);

        return convertToDto(savedEnrollment);
    }

    // =========================
    // DELETE ENROLLMENT
    // =========================

    public void deleteEnrollment(Long id, Authentication authentication) {

        Enrollment enrollment = enrollmentRepository.findById(id)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Enrollment", "id", id));

        // STUDENT: ownership check
        if (hasRole(authentication, "ROLE_STUDENT")) {
            User student = getLoggedInUser(authentication);

            if (!enrollment.getStudent().getId().equals(student.getId())) {
                throw new AccessDeniedException(
                        "You can only delete your own enrollment");
            }
        }

        enrollmentRepository.delete(enrollment);
    }

    // =========================
    // HELPER METHODS
    // =========================

    private void validateStudentScheduleConflict(User student, Course newCourse) {
        List<Schedule> newCourseSchedules = scheduleRepository
                .findByCourseIdAndStatusNot(newCourse.getId(), ScheduleStatus.CANCELLED.name());

        if (newCourseSchedules.isEmpty()) {
            return;
        }

        List<Long> enrolledCourseIds = enrollmentRepository
                .findByStudentIdAndStatus(student.getId(), EnrollmentStatus.ENROLLED)
                .stream()
                .filter(Enrollment::isActive)
                .filter(enrollment -> enrollment.getCourse() != null && enrollment.getCourse().getId() != null)
                .map(enrollment -> enrollment.getCourse().getId())
                .distinct()
                .collect(Collectors.toList());

        if (enrolledCourseIds.isEmpty()) {
            return;
        }

        List<Schedule> existingSchedules = scheduleRepository
                .findByCourseIdInAndStatusNot(enrolledCourseIds, ScheduleStatus.CANCELLED.name());

        for (Schedule existingSchedule : existingSchedules) {
            if (existingSchedule.isCancelled()) {
                continue;
            }

            for (Schedule newSchedule : newCourseSchedules) {
                if (newSchedule.isCancelled()) {
                    continue;
                }

                if (hasScheduleConflict(existingSchedule, newSchedule)) {
                    throw new IllegalStateException(
                            buildScheduleConflictMessage(existingSchedule, newSchedule));
                }
            }
        }
    }

    private boolean hasScheduleConflict(Schedule existingSchedule, Schedule newSchedule) {
        if (existingSchedule.getDayOfWeek() == null || newSchedule.getDayOfWeek() == null
                || existingSchedule.getStartTime() == null || existingSchedule.getEndTime() == null
                || newSchedule.getStartTime() == null || newSchedule.getEndTime() == null) {
            return false;
        }

        return existingSchedule.getDayOfWeek().equals(newSchedule.getDayOfWeek())
                && existingSchedule.overlapsWith(newSchedule.getStartTime(), newSchedule.getEndTime());
    }

    private String buildScheduleConflictMessage(Schedule existingSchedule, Schedule newSchedule) {
        String existingCourseLabel = existingSchedule.getCourse() != null
                && existingSchedule.getCourse().getCourseName() != null
                ? "'" + existingSchedule.getCourse().getCourseName() + "'"
                : "an enrolled course";

        return "Schedule conflict: Student already has " + existingCourseLabel
                + " scheduled on " + existingSchedule.getDayOfWeek()
                + " (" + existingSchedule.getTimeSlot() + "), which overlaps with "
                + newSchedule.getDayOfWeek() + " (" + newSchedule.getTimeSlot() + ").";
    }

    private User getLoggedInUser(Authentication authentication) {
        return userRepository.findByUsername(authentication.getName())
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "User", "username", authentication.getName()));
    }

    private boolean hasRole(Authentication authentication, String role) {
        return authentication.getAuthorities()
                .stream()
                .anyMatch(a -> a.getAuthority().equals(role));
    }

  private EnrollmentDto convertToDto(Enrollment enrollment) {

        EnrollmentDto dto = new EnrollmentDto();

        dto.setId(enrollment.getId());
        dto.setEnrollmentDate(enrollment.getEnrollmentDate());

        dto.setStatus(enrollment.getStatus());

        // Student info
        dto.setStudentId(enrollment.getStudent().getId());
        dto.setStudentName(enrollment.getStudent().getFullName());

        // Course info
        dto.setCourseId(enrollment.getCourse().getId());
        dto.setCourseCode(enrollment.getCourse().getCourseCode());
        dto.setCourseName(enrollment.getCourse().getCourseName());

        return dto;
    }


    // count enrollments by status
    public long getPendingEnrollmentsCount() {
        return enrollmentRepository.countByStatus(EnrollmentStatus.PENDING);
    }

    public long getResolvedToday() {
        return enrollmentRepository.countResolvedToday();
    }

    public Enrollment getLatestEnrollment() {
        return enrollmentRepository.findTopByOrderByEnrollmentDateDesc()
                .orElse(null);  // Return null if no enrollments
    }
    
}
