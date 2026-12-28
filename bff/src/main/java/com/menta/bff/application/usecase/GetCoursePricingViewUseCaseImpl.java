package com.menta.bff.application.usecase;

import com.menta.bff.application.dto.ManagedCourse;
import com.menta.bff.application.dto.ManagedCoursePricing;
import com.menta.bff.application.port.out.PhysicalCourseManagementApiClient;
import com.menta.bff.application.port.out.PhysicalCourseManagementApiClient.CourseManagementException;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.PricingManagementException.Code;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient.ServiceUnavailableException;
import java.time.ZoneId;
import java.util.Optional;
import lombok.RequiredArgsConstructor;

/** Implementation of {@link GetCoursePricingViewUseCase}. */
@RequiredArgsConstructor
public class GetCoursePricingViewUseCaseImpl implements GetCoursePricingViewUseCase {

    private final PhysicalCourseManagementApiClient courseApiClient;
    private final PhysicalCoursePricingManagementApiClient pricingApiClient;
    private final ZoneId displayZone;

    @Override
    public CoursePricingView execute(String accessToken, String courseId) {
        String token = CoursePricingSupport.token(accessToken);
        String id = CoursePricingSupport.courseId(courseId);
        ManagedCourse course = findCourse(token, id);
        ManagedCourseView courseView = CourseManagementSupport.view(course, displayZone);
        Optional<ManagedCoursePricing> pricing = pricingApiClient.findPricing(token, id);
        return pricing.map(found -> published(courseView, found)).orElseGet(() -> unpublished(courseView));
    }

    /** Looks for the course among the caller's own, wording the Physical API's refusals as pricing ones. */
    private ManagedCourse findCourse(String token, String id) {
        try {
            return courseApiClient.listCourses(token).stream()
                    .filter(course -> id.equalsIgnoreCase(course.courseId()))
                    .findFirst()
                    .orElseThrow(() -> new PricingManagementException(Code.COURSE_NOT_FOUND));
        } catch (CourseManagementException e) {
            throw switch (e.getCode()) {
                case COURSE_NOT_OWNED -> new PricingManagementException(Code.COURSE_NOT_OWNED);
                case COURSE_NOT_FOUND -> new PricingManagementException(Code.COURSE_NOT_FOUND);
                default -> new ServiceUnavailableException("Physical API refused the course list: " + e.getCode());
            };
        } catch (PhysicalCourseManagementApiClient.ServiceUnavailableException e) {
            throw new ServiceUnavailableException("Physical API unavailable", e);
        }
    }

    private CoursePricingView published(ManagedCourseView course, ManagedCoursePricing pricing) {
        return new CoursePricingView(course.courseId(), course.title(), course.professorName(),
                course.scheduleLabel(), true, pricing.monthlyPrice(),
                ClassLabels.amount(pricing.monthlyPrice(), pricing.currency()), pricing.currency(),
                pricing.individualSurchargePercent(), pricing.version(),
                ClassLabels.moment(pricing.updatedAt(), displayZone));
    }

    private static CoursePricingView unpublished(ManagedCourseView course) {
        return new CoursePricingView(course.courseId(), course.title(), course.professorName(),
                course.scheduleLabel(), false, null, null, null, null, null, null);
    }
}
