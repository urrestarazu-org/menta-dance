package com.menta.bff.infrastructure.config;

import com.menta.bff.application.port.out.AccessTokenClaimsReader;
import com.menta.bff.application.port.out.AdminBillingApiClient;
import com.menta.bff.application.port.out.AdminUsersApiClient;
import com.menta.bff.application.port.out.AuthApiClient;
import com.menta.bff.application.port.out.BillingApiClient;
import com.menta.bff.application.port.out.CatalogApiClient;
import com.menta.bff.application.port.out.InstructorDisplayNameSource;
import com.menta.bff.application.port.out.PaymentApiClient;
import com.menta.bff.application.port.out.PhysicalAttendanceApiClient;
import com.menta.bff.application.port.out.PhysicalCourseManagementApiClient;
import com.menta.bff.application.port.out.PhysicalCoursePricingManagementApiClient;
import com.menta.bff.application.port.out.PhysicalDeviceManagementApiClient;
import com.menta.bff.application.port.out.PhysicalPurchaseApiClient;
import com.menta.bff.application.port.out.PhysicalReceptionApiClient;
import com.menta.bff.application.port.out.PhysicalSessionsApiClient;
import com.menta.bff.application.port.out.SessionTokenRepository;
import com.menta.bff.application.port.out.SubscriptionApiClient;
import com.menta.bff.application.port.out.VirtualApiClient;
import com.menta.bff.application.port.out.VirtualCourseManagementApiClient;
import com.menta.bff.application.port.out.VirtualVideoManagementApiClient;
import com.menta.bff.application.usecase.AccountActivationUseCase;
import com.menta.bff.application.usecase.AccountActivationUseCaseImpl;
import com.menta.bff.application.usecase.ApprovePaymentUseCase;
import com.menta.bff.application.usecase.ApprovePaymentUseCaseImpl;
import com.menta.bff.application.usecase.AssignTrialSubscriptionUseCase;
import com.menta.bff.application.usecase.AssignTrialSubscriptionUseCaseImpl;
import com.menta.bff.application.usecase.BatchCreateCourseSessionsUseCase;
import com.menta.bff.application.usecase.BatchCreateCourseSessionsUseCaseImpl;
import com.menta.bff.application.usecase.CancelSubscriptionUseCase;
import com.menta.bff.application.usecase.CancelSubscriptionUseCaseImpl;
import com.menta.bff.application.usecase.CancelUserSubscriptionUseCase;
import com.menta.bff.application.usecase.CancelUserSubscriptionUseCaseImpl;
import com.menta.bff.application.usecase.ChangeUserRoleUseCase;
import com.menta.bff.application.usecase.ChangeUserRoleUseCaseImpl;
import com.menta.bff.application.usecase.CompleteLessonUseCase;
import com.menta.bff.application.usecase.CompleteLessonUseCaseImpl;
import com.menta.bff.application.usecase.CorrectPaymentUseCase;
import com.menta.bff.application.usecase.CorrectPaymentUseCaseImpl;
import com.menta.bff.application.usecase.CreateCourseSessionUseCase;
import com.menta.bff.application.usecase.CreateCourseSessionUseCaseImpl;
import com.menta.bff.application.usecase.CreateManagedCourseUseCase;
import com.menta.bff.application.usecase.CreateManagedCourseUseCaseImpl;
import com.menta.bff.application.usecase.CreateUserUseCase;
import com.menta.bff.application.usecase.CreateUserUseCaseImpl;
import com.menta.bff.application.usecase.CreateVirtualCourseUseCase;
import com.menta.bff.application.usecase.CreateVirtualCourseUseCaseImpl;
import com.menta.bff.application.usecase.CreateVirtualLessonUseCase;
import com.menta.bff.application.usecase.CreateVirtualLessonUseCaseImpl;
import com.menta.bff.application.usecase.CreateVirtualModuleUseCase;
import com.menta.bff.application.usecase.CreateVirtualModuleUseCaseImpl;
import com.menta.bff.application.usecase.DeleteVideoUseCase;
import com.menta.bff.application.usecase.DeleteVideoUseCaseImpl;
import com.menta.bff.application.usecase.DeleteVirtualCourseUseCase;
import com.menta.bff.application.usecase.DeleteVirtualCourseUseCaseImpl;
import com.menta.bff.application.usecase.DeleteVirtualLessonUseCase;
import com.menta.bff.application.usecase.DeleteVirtualLessonUseCaseImpl;
import com.menta.bff.application.usecase.DescribeSessionConflictsUseCase;
import com.menta.bff.application.usecase.DescribeSessionConflictsUseCaseImpl;
import com.menta.bff.application.usecase.GetAssignedSessionsUseCase;
import com.menta.bff.application.usecase.GetAssignedSessionsUseCaseImpl;
import com.menta.bff.application.usecase.GetAttendanceHistoryUseCase;
import com.menta.bff.application.usecase.GetAttendanceHistoryUseCaseImpl;
import com.menta.bff.application.usecase.GetCatalogViewUseCase;
import com.menta.bff.application.usecase.GetCatalogViewUseCaseImpl;
import com.menta.bff.application.usecase.GetClassDetailViewUseCase;
import com.menta.bff.application.usecase.GetClassDetailViewUseCaseImpl;
import com.menta.bff.application.usecase.GetClassesViewUseCase;
import com.menta.bff.application.usecase.GetClassesViewUseCaseImpl;
import com.menta.bff.application.usecase.GetContinueLearningUseCase;
import com.menta.bff.application.usecase.GetContinueLearningUseCaseImpl;
import com.menta.bff.application.usecase.GetCourseDetailViewUseCase;
import com.menta.bff.application.usecase.GetCourseDetailViewUseCaseImpl;
import com.menta.bff.application.usecase.GetCoursePricingViewUseCase;
import com.menta.bff.application.usecase.GetCoursePricingViewUseCaseImpl;
import com.menta.bff.application.usecase.GetCourseSessionRosterUseCase;
import com.menta.bff.application.usecase.GetCourseSessionRosterUseCaseImpl;
import com.menta.bff.application.usecase.GetCourseSessionUseCase;
import com.menta.bff.application.usecase.GetCourseSessionUseCaseImpl;
import com.menta.bff.application.usecase.GetDashboardViewUseCase;
import com.menta.bff.application.usecase.GetDashboardViewUseCaseImpl;
import com.menta.bff.application.usecase.GetDeviceUseCase;
import com.menta.bff.application.usecase.GetDeviceUseCaseImpl;
import com.menta.bff.application.usecase.GetExceptionPurchaseUseCase;
import com.menta.bff.application.usecase.GetExceptionPurchaseUseCaseImpl;
import com.menta.bff.application.usecase.GetLessonViewUseCase;
import com.menta.bff.application.usecase.GetLessonViewUseCaseImpl;
import com.menta.bff.application.usecase.GetManagedCourseUseCase;
import com.menta.bff.application.usecase.GetManagedCourseUseCaseImpl;
import com.menta.bff.application.usecase.GetManagedVirtualCourseUseCase;
import com.menta.bff.application.usecase.GetManagedVirtualCourseUseCaseImpl;
import com.menta.bff.application.usecase.GetManagedVirtualLessonUseCase;
import com.menta.bff.application.usecase.GetManagedVirtualLessonUseCaseImpl;
import com.menta.bff.application.usecase.GetPaymentDetailUseCase;
import com.menta.bff.application.usecase.GetPaymentDetailUseCaseImpl;
import com.menta.bff.application.usecase.GetPaymentHistoryUseCase;
import com.menta.bff.application.usecase.GetPaymentHistoryUseCaseImpl;
import com.menta.bff.application.usecase.GetPaymentProgressUseCase;
import com.menta.bff.application.usecase.GetPaymentProgressUseCaseImpl;
import com.menta.bff.application.usecase.GetPaymentProofUseCase;
import com.menta.bff.application.usecase.GetPaymentProofUseCaseImpl;
import com.menta.bff.application.usecase.GetPaymentStatusUseCase;
import com.menta.bff.application.usecase.GetPaymentStatusUseCaseImpl;
import com.menta.bff.application.usecase.GetPlansViewUseCase;
import com.menta.bff.application.usecase.GetPlansViewUseCaseImpl;
import com.menta.bff.application.usecase.GetSessionRosterUseCase;
import com.menta.bff.application.usecase.GetSessionRosterUseCaseImpl;
import com.menta.bff.application.usecase.GetSubscriptionHistoryUseCase;
import com.menta.bff.application.usecase.GetSubscriptionHistoryUseCaseImpl;
import com.menta.bff.application.usecase.GetUpcomingClassesUseCase;
import com.menta.bff.application.usecase.GetUpcomingClassesUseCaseImpl;
import com.menta.bff.application.usecase.GetUserDetailUseCase;
import com.menta.bff.application.usecase.GetUserDetailUseCaseImpl;
import com.menta.bff.application.usecase.GetUserSubscriptionsUseCase;
import com.menta.bff.application.usecase.GetUserSubscriptionsUseCaseImpl;
import com.menta.bff.application.usecase.GetValidAccessTokenUseCase;
import com.menta.bff.application.usecase.GetValidAccessTokenUseCaseImpl;
import com.menta.bff.application.usecase.IssuePasswordResetUseCase;
import com.menta.bff.application.usecase.IssuePasswordResetUseCaseImpl;
import com.menta.bff.application.usecase.ListCourseSessionsUseCase;
import com.menta.bff.application.usecase.ListCourseSessionsUseCaseImpl;
import com.menta.bff.application.usecase.ListDevicesUseCase;
import com.menta.bff.application.usecase.ListDevicesUseCaseImpl;
import com.menta.bff.application.usecase.ListExceptionPurchasesUseCase;
import com.menta.bff.application.usecase.ListExceptionPurchasesUseCaseImpl;
import com.menta.bff.application.usecase.ListInstructorsUseCase;
import com.menta.bff.application.usecase.ListInstructorsUseCaseImpl;
import com.menta.bff.application.usecase.ListManagedCoursesUseCase;
import com.menta.bff.application.usecase.ListManagedCoursesUseCaseImpl;
import com.menta.bff.application.usecase.ListManagedVideosUseCase;
import com.menta.bff.application.usecase.ListManagedVideosUseCaseImpl;
import com.menta.bff.application.usecase.ListManagedVirtualCoursesUseCase;
import com.menta.bff.application.usecase.ListManagedVirtualCoursesUseCaseImpl;
import com.menta.bff.application.usecase.ListPendingPaymentsUseCase;
import com.menta.bff.application.usecase.ListPendingPaymentsUseCaseImpl;
import com.menta.bff.application.usecase.ListTodaySessionsUseCase;
import com.menta.bff.application.usecase.ListTodaySessionsUseCaseImpl;
import com.menta.bff.application.usecase.ListTrialPlansUseCase;
import com.menta.bff.application.usecase.ListTrialPlansUseCaseImpl;
import com.menta.bff.application.usecase.ListUsersUseCase;
import com.menta.bff.application.usecase.ListUsersUseCaseImpl;
import com.menta.bff.application.usecase.ListVideoChoicesUseCase;
import com.menta.bff.application.usecase.ListVideoChoicesUseCaseImpl;
import com.menta.bff.application.usecase.LoginUseCase;
import com.menta.bff.application.usecase.LoginUseCaseImpl;
import com.menta.bff.application.usecase.LogoutUseCase;
import com.menta.bff.application.usecase.LogoutUseCaseImpl;
import com.menta.bff.application.usecase.PayPhysicalPurchaseByTransferUseCase;
import com.menta.bff.application.usecase.PayPhysicalPurchaseByTransferUseCaseImpl;
import com.menta.bff.application.usecase.PayPhysicalPurchaseUseCase;
import com.menta.bff.application.usecase.PayPhysicalPurchaseUseCaseImpl;
import com.menta.bff.application.usecase.PreviewVideoUseCase;
import com.menta.bff.application.usecase.PreviewVideoUseCaseImpl;
import com.menta.bff.application.usecase.PublishVirtualCourseUseCase;
import com.menta.bff.application.usecase.PublishVirtualCourseUseCaseImpl;
import com.menta.bff.application.usecase.QuotePhysicalPurchaseUseCase;
import com.menta.bff.application.usecase.QuotePhysicalPurchaseUseCaseImpl;
import com.menta.bff.application.usecase.RegisterAccountUseCase;
import com.menta.bff.application.usecase.RegisterAccountUseCaseImpl;
import com.menta.bff.application.usecase.RegisterDeviceUseCase;
import com.menta.bff.application.usecase.RegisterDeviceUseCaseImpl;
import com.menta.bff.application.usecase.RegisterManualCheckInUseCase;
import com.menta.bff.application.usecase.RegisterManualCheckInUseCaseImpl;
import com.menta.bff.application.usecase.RejectPaymentUseCase;
import com.menta.bff.application.usecase.RejectPaymentUseCaseImpl;
import com.menta.bff.application.usecase.RenameVideoUseCase;
import com.menta.bff.application.usecase.RenameVideoUseCaseImpl;
import com.menta.bff.application.usecase.ReorderVirtualModulesUseCase;
import com.menta.bff.application.usecase.ReorderVirtualModulesUseCaseImpl;
import com.menta.bff.application.usecase.RequestPasswordResetUseCase;
import com.menta.bff.application.usecase.RequestPasswordResetUseCaseImpl;
import com.menta.bff.application.usecase.ResendActivationUseCase;
import com.menta.bff.application.usecase.ResendActivationUseCaseImpl;
import com.menta.bff.application.usecase.ResetPasswordUseCase;
import com.menta.bff.application.usecase.ResetPasswordUseCaseImpl;
import com.menta.bff.application.usecase.ResolveExceptionPurchaseUseCase;
import com.menta.bff.application.usecase.ResolveExceptionPurchaseUseCaseImpl;
import com.menta.bff.application.usecase.ResolveOwnInstructorUseCase;
import com.menta.bff.application.usecase.ResolveOwnInstructorUseCaseImpl;
import com.menta.bff.application.usecase.ResolveSessionWindowUseCase;
import com.menta.bff.application.usecase.ResolveSessionWindowUseCaseImpl;
import com.menta.bff.application.usecase.RevokeDeviceUseCase;
import com.menta.bff.application.usecase.RevokeDeviceUseCaseImpl;
import com.menta.bff.application.usecase.RotateDeviceSecretUseCase;
import com.menta.bff.application.usecase.RotateDeviceSecretUseCaseImpl;
import com.menta.bff.application.usecase.SaveLessonPositionUseCase;
import com.menta.bff.application.usecase.SaveLessonPositionUseCaseImpl;
import com.menta.bff.application.usecase.SubmitPaymentProofUseCase;
import com.menta.bff.application.usecase.SubmitPaymentProofUseCaseImpl;
import com.menta.bff.application.usecase.SubscribeByBankTransferUseCase;
import com.menta.bff.application.usecase.SubscribeByBankTransferUseCaseImpl;
import com.menta.bff.application.usecase.SubscribeToPlanUseCase;
import com.menta.bff.application.usecase.SubscribeToPlanUseCaseImpl;
import com.menta.bff.application.usecase.SwapVirtualLessonsUseCase;
import com.menta.bff.application.usecase.SwapVirtualLessonsUseCaseImpl;
import com.menta.bff.application.usecase.UnpublishVirtualCourseUseCase;
import com.menta.bff.application.usecase.UnpublishVirtualCourseUseCaseImpl;
import com.menta.bff.application.usecase.UpdateCoursePricingUseCase;
import com.menta.bff.application.usecase.UpdateCoursePricingUseCaseImpl;
import com.menta.bff.application.usecase.UpdateCourseSessionUseCase;
import com.menta.bff.application.usecase.UpdateCourseSessionUseCaseImpl;
import com.menta.bff.application.usecase.UpdateManagedCourseUseCase;
import com.menta.bff.application.usecase.UpdateManagedCourseUseCaseImpl;
import com.menta.bff.application.usecase.UpdateUserProfileUseCase;
import com.menta.bff.application.usecase.UpdateUserProfileUseCaseImpl;
import com.menta.bff.application.usecase.UpdateVirtualCourseUseCase;
import com.menta.bff.application.usecase.UpdateVirtualCourseUseCaseImpl;
import com.menta.bff.application.usecase.UpdateVirtualLessonUseCase;
import com.menta.bff.application.usecase.UpdateVirtualLessonUseCaseImpl;
import com.menta.bff.application.usecase.UpdateVirtualModuleUseCase;
import com.menta.bff.application.usecase.UpdateVirtualModuleUseCaseImpl;
import com.menta.bff.infrastructure.web.filter.TokenRefreshFilter;
import java.time.Clock;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration for use case beans.
 *
 * <p>Wires up application layer use cases with infrastructure adapters.
 * </p>
 */
@Configuration
public class UseCaseConfig {

    @Bean
    public LoginUseCase loginUseCase(
            AuthApiClient authApiClient,
            SessionTokenRepository sessionTokenRepository,
            AccessTokenClaimsReader accessTokenClaimsReader
    ) {
        return new LoginUseCaseImpl(authApiClient, sessionTokenRepository, accessTokenClaimsReader);
    }

    @Bean
    public LogoutUseCase logoutUseCase(
            AuthApiClient authApiClient,
            SessionTokenRepository sessionTokenRepository,
            GetValidAccessTokenUseCase getValidAccessTokenUseCase
    ) {
        return new LogoutUseCaseImpl(authApiClient, sessionTokenRepository, getValidAccessTokenUseCase);
    }

    @Bean
    public RegisterAccountUseCase registerAccountUseCase(AuthApiClient authApiClient) {
        return new RegisterAccountUseCaseImpl(authApiClient);
    }

    @Bean
    public ResendActivationUseCase resendActivationUseCase(AuthApiClient authApiClient) {
        return new ResendActivationUseCaseImpl(authApiClient);
    }

    @Bean
    public RequestPasswordResetUseCase requestPasswordResetUseCase(AuthApiClient authApiClient) {
        return new RequestPasswordResetUseCaseImpl(authApiClient);
    }

    @Bean
    public ResetPasswordUseCase resetPasswordUseCase(AuthApiClient authApiClient) {
        return new ResetPasswordUseCaseImpl(authApiClient);
    }

    @Bean
    public AccountActivationUseCase accountActivationUseCase(AuthApiClient authApiClient) {
        return new AccountActivationUseCaseImpl(authApiClient);
    }

    @Bean
    public GetValidAccessTokenUseCase getValidAccessTokenUseCase(
            AuthApiClient authApiClient,
            SessionTokenRepository sessionTokenRepository
    ) {
        return new GetValidAccessTokenUseCaseImpl(authApiClient, sessionTokenRepository);
    }

    @Bean
    public TokenRefreshFilter tokenRefreshFilter(GetValidAccessTokenUseCase getValidAccessTokenUseCase) {
        return new TokenRefreshFilter(getValidAccessTokenUseCase);
    }

    @Bean
    public GetCourseDetailViewUseCase getCourseDetailViewUseCase(VirtualApiClient virtualApiClient) {
        return new GetCourseDetailViewUseCaseImpl(virtualApiClient);
    }

    @Bean
    public GetLessonViewUseCase getLessonViewUseCase(VirtualApiClient virtualApiClient) {
        return new GetLessonViewUseCaseImpl(virtualApiClient);
    }

    /** Marking a lesson as completed from the lesson page (#364). */
    @Bean
    public CompleteLessonUseCase completeLessonUseCase(VirtualApiClient virtualApiClient) {
        return new CompleteLessonUseCaseImpl(virtualApiClient);
    }

    /** Saving the playback position from the lesson player (#364). */
    @Bean
    public SaveLessonPositionUseCase saveLessonPositionUseCase(VirtualApiClient virtualApiClient) {
        return new SaveLessonPositionUseCaseImpl(virtualApiClient);
    }

    @Bean
    public GetPlansViewUseCase getPlansViewUseCase(
            BillingApiClient billingApiClient, SubscriptionApiClient subscriptionApiClient,
            ClassesProperties classesProperties) {
        return new GetPlansViewUseCaseImpl(billingApiClient, subscriptionApiClient,
                classesProperties.getDisplayZone(), () -> UUID.randomUUID().toString());
    }

    /**
     * The subscription card of a student's dashboard (#363). Dates are shown in the academy's
     * display zone; the API speaks UTC (ADR-0048).
     */
    @Bean
    public GetDashboardViewUseCase getDashboardViewUseCase(
            BillingApiClient billingApiClient, SubscriptionApiClient subscriptionApiClient,
            ClassesProperties classesProperties, ObjectProvider<Clock> clockProvider) {
        return new GetDashboardViewUseCaseImpl(
                billingApiClient, subscriptionApiClient, classesProperties.getDisplayZone(),
                clockProvider.getIfAvailable(Clock::systemUTC));
    }

    /** The student cancelling their own subscription (#363). The access end is shown in the display zone. */
    @Bean
    public CancelSubscriptionUseCase cancelSubscriptionUseCase(
            SubscriptionApiClient subscriptionApiClient, ClassesProperties classesProperties) {
        return new CancelSubscriptionUseCaseImpl(subscriptionApiClient, classesProperties.getDisplayZone());
    }

    /** The "Continuar" section of a student's dashboard (#363). */
    @Bean
    public GetContinueLearningUseCase getContinueLearningUseCase(VirtualApiClient virtualApiClient) {
        return new GetContinueLearningUseCaseImpl(virtualApiClient);
    }

    /** The subscriptions section of the student's history page (#363). Dates in the display zone. */
    @Bean
    public GetSubscriptionHistoryUseCase getSubscriptionHistoryUseCase(
            SubscriptionApiClient subscriptionApiClient, BillingApiClient billingApiClient,
            ClassesProperties classesProperties) {
        return new GetSubscriptionHistoryUseCaseImpl(
                subscriptionApiClient, billingApiClient, classesProperties.getDisplayZone());
    }

    /** The payments section of the student's history page (#363). Dates in the display zone. */
    @Bean
    public GetPaymentHistoryUseCase getPaymentHistoryUseCase(
            PaymentApiClient paymentApiClient, ClassesProperties classesProperties) {
        return new GetPaymentHistoryUseCaseImpl(paymentApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public GetCatalogViewUseCase getCatalogViewUseCase(CatalogApiClient catalogApiClient) {
        return new GetCatalogViewUseCaseImpl(catalogApiClient);
    }

    @Bean
    public GetClassesViewUseCase getClassesViewUseCase(
            CatalogApiClient catalogApiClient, ClassesProperties classesProperties) {
        return new GetClassesViewUseCaseImpl(catalogApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public GetClassDetailViewUseCase getClassDetailViewUseCase(
            CatalogApiClient catalogApiClient, BillingApiClient billingApiClient,
            PhysicalSessionsApiClient physicalSessionsApiClient, ClassesProperties classesProperties) {
        return new GetClassDetailViewUseCaseImpl(
                catalogApiClient, billingApiClient, physicalSessionsApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public QuotePhysicalPurchaseUseCase quotePhysicalPurchaseUseCase(
            PhysicalPurchaseApiClient purchaseApiClient, CatalogApiClient catalogApiClient,
            ClassesProperties classesProperties) {
        return new QuotePhysicalPurchaseUseCaseImpl(purchaseApiClient, catalogApiClient,
                classesProperties.getDisplayZone(), () -> UUID.randomUUID().toString());
    }

    @Bean
    public PayPhysicalPurchaseUseCase payPhysicalPurchaseUseCase(PhysicalPurchaseApiClient purchaseApiClient) {
        return new PayPhysicalPurchaseUseCaseImpl(purchaseApiClient);
    }

    @Bean
    public SubscribeToPlanUseCase subscribeToPlanUseCase(SubscriptionApiClient subscriptionApiClient) {
        return new SubscribeToPlanUseCaseImpl(subscriptionApiClient);
    }

    @Bean
    public PayPhysicalPurchaseByTransferUseCase payPhysicalPurchaseByTransferUseCase(
            PhysicalPurchaseApiClient purchaseApiClient) {
        return new PayPhysicalPurchaseByTransferUseCaseImpl(purchaseApiClient);
    }

    @Bean
    public GetPaymentProgressUseCase getPaymentProgressUseCase(PhysicalPurchaseApiClient purchaseApiClient) {
        return new GetPaymentProgressUseCaseImpl(purchaseApiClient);
    }

    /** Proof of a bank transfer (#553, #362): one upload step for the class purchase and the subscription. */
    @Bean
    public SubmitPaymentProofUseCase submitPaymentProofUseCase(PaymentApiClient paymentApiClient) {
        return new SubmitPaymentProofUseCaseImpl(paymentApiClient);
    }

    /** Subscription paid by bank transfer (#362); the public catalog only adds the plan name. */
    @Bean
    public SubscribeByBankTransferUseCase subscribeByBankTransferUseCase(
            SubscriptionApiClient subscriptionApiClient, BillingApiClient billingApiClient) {
        return new SubscribeByBankTransferUseCaseImpl(subscriptionApiClient, billingApiClient);
    }

    /** Status page of one of the student's payments (#362), whatever it pays. */
    @Bean
    public GetPaymentStatusUseCase getPaymentStatusUseCase(PaymentApiClient paymentApiClient) {
        return new GetPaymentStatusUseCaseImpl(paymentApiClient);
    }

    @Bean
    public GetAssignedSessionsUseCase getAssignedSessionsUseCase(
            PhysicalSessionsApiClient physicalSessionsApiClient, ObjectProvider<Clock> clockProvider,
            ClassesProperties classesProperties) {
        return new GetAssignedSessionsUseCaseImpl(physicalSessionsApiClient,
                clockProvider.getIfAvailable(Clock::systemUTC), classesProperties.getDisplayZone());
    }

    /**
     * The upcoming classes of the student's "Mis clases" page (#366): the next 31 days from the injectable
     * {@link Clock}, shown in the display zone.
     */
    @Bean
    public GetUpcomingClassesUseCase getUpcomingClassesUseCase(
            PhysicalSessionsApiClient physicalSessionsApiClient, ObjectProvider<Clock> clockProvider,
            ClassesProperties classesProperties) {
        return new GetUpcomingClassesUseCaseImpl(physicalSessionsApiClient,
                clockProvider.getIfAvailable(Clock::systemUTC), classesProperties.getDisplayZone());
    }

    /**
     * The monthly attendance history of the student's "Mis clases" page (#366): the month is a calendar month of
     * the display zone, sent upstream as a UTC range; "now" comes from the injectable {@link Clock}.
     */
    @Bean
    public GetAttendanceHistoryUseCase getAttendanceHistoryUseCase(
            PhysicalAttendanceApiClient physicalAttendanceApiClient, ObjectProvider<Clock> clockProvider,
            ClassesProperties classesProperties) {
        return new GetAttendanceHistoryUseCaseImpl(physicalAttendanceApiClient,
                clockProvider.getIfAvailable(Clock::systemUTC), classesProperties.getDisplayZone());
    }

    @Bean
    public ListUsersUseCase listUsersUseCase(
            AdminUsersApiClient adminUsersApiClient, ClassesProperties classesProperties) {
        return new ListUsersUseCaseImpl(adminUsersApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public CreateUserUseCase createUserUseCase(AdminUsersApiClient adminUsersApiClient) {
        return new CreateUserUseCaseImpl(adminUsersApiClient);
    }

    /** #911: the detail page of an account; its days and moments are worded in the academy's display zone. */
    @Bean
    public GetUserDetailUseCase getUserDetailUseCase(
            AdminUsersApiClient adminUsersApiClient, ClassesProperties classesProperties) {
        return new GetUserDetailUseCaseImpl(adminUsersApiClient, classesProperties.getDisplayZone());
    }

    /** #371: the subscriptions of an account on its detail page; days in the academy's display zone. */
    @Bean
    public GetUserSubscriptionsUseCase getUserSubscriptionsUseCase(
            AdminBillingApiClient adminBillingApiClient, ClassesProperties classesProperties) {
        return new GetUserSubscriptionsUseCaseImpl(adminBillingApiClient, classesProperties.getDisplayZone());
    }

    /** #371: the plans a trial can be granted on, from the public catalog. */
    @Bean
    public ListTrialPlansUseCase listTrialPlansUseCase(BillingApiClient billingApiClient) {
        return new ListTrialPlansUseCaseImpl(billingApiClient);
    }

    /** #371: the trial grant; its end day is worded in the academy's display zone. */
    @Bean
    public AssignTrialSubscriptionUseCase assignTrialSubscriptionUseCase(
            AdminBillingApiClient adminBillingApiClient, ClassesProperties classesProperties) {
        return new AssignTrialSubscriptionUseCaseImpl(adminBillingApiClient, classesProperties.getDisplayZone());
    }

    /** #371: the administrator's cancellation of a subscription; the last day of access in the display zone. */
    @Bean
    public CancelUserSubscriptionUseCase cancelUserSubscriptionUseCase(
            AdminBillingApiClient adminBillingApiClient, ClassesProperties classesProperties) {
        return new CancelUserSubscriptionUseCaseImpl(adminBillingApiClient, classesProperties.getDisplayZone());
    }

    /** #911: the password reset of an account; the expiry is worded in the academy's display zone. */
    @Bean
    public IssuePasswordResetUseCase issuePasswordResetUseCase(
            AdminUsersApiClient adminUsersApiClient, ClassesProperties classesProperties) {
        return new IssuePasswordResetUseCaseImpl(adminUsersApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public ChangeUserRoleUseCase changeUserRoleUseCase(
            AdminUsersApiClient adminUsersApiClient, AccessTokenClaimsReader accessTokenClaimsReader) {
        return new ChangeUserRoleUseCaseImpl(adminUsersApiClient, accessTokenClaimsReader);
    }

    @Bean
    public UpdateUserProfileUseCase updateUserProfileUseCase(AdminUsersApiClient adminUsersApiClient) {
        return new UpdateUserProfileUseCaseImpl(adminUsersApiClient);
    }

    /** #372: the QR readers list; expiries are worded in the academy's display zone. */
    @Bean
    public ListDevicesUseCase listDevicesUseCase(
            PhysicalDeviceManagementApiClient deviceApiClient, ClassesProperties classesProperties,
            ObjectProvider<Clock> clockProvider) {
        return new ListDevicesUseCaseImpl(
                deviceApiClient, classesProperties.getDisplayZone(), clockProvider.getIfAvailable(Clock::systemUTC));
    }

    /** #372: one QR reader, for the rotation and revocation confirmation pages. */
    @Bean
    public GetDeviceUseCase getDeviceUseCase(
            PhysicalDeviceManagementApiClient deviceApiClient, ClassesProperties classesProperties,
            ObjectProvider<Clock> clockProvider) {
        return new GetDeviceUseCaseImpl(
                deviceApiClient, classesProperties.getDisplayZone(), clockProvider.getIfAvailable(Clock::systemUTC));
    }

    /** #372: the registration of a QR reader; the expiry day is a day of the academy's display zone. */
    @Bean
    public RegisterDeviceUseCase registerDeviceUseCase(
            PhysicalDeviceManagementApiClient deviceApiClient, ClassesProperties classesProperties,
            ObjectProvider<Clock> clockProvider) {
        return new RegisterDeviceUseCaseImpl(
                deviceApiClient, classesProperties.getDisplayZone(), clockProvider.getIfAvailable(Clock::systemUTC));
    }

    /** #372: the secret rotation of a QR reader. */
    @Bean
    public RotateDeviceSecretUseCase rotateDeviceSecretUseCase(
            PhysicalDeviceManagementApiClient deviceApiClient, ClassesProperties classesProperties,
            ObjectProvider<Clock> clockProvider) {
        return new RotateDeviceSecretUseCaseImpl(
                deviceApiClient, classesProperties.getDisplayZone(), clockProvider.getIfAvailable(Clock::systemUTC));
    }

    /** #372: the revocation of a QR reader. */
    @Bean
    public RevokeDeviceUseCase revokeDeviceUseCase(
            PhysicalDeviceManagementApiClient deviceApiClient, ClassesProperties classesProperties,
            ObjectProvider<Clock> clockProvider) {
        return new RevokeDeviceUseCaseImpl(
                deviceApiClient, classesProperties.getDisplayZone(), clockProvider.getIfAvailable(Clock::systemUTC));
    }

    /**
     * Agenda of the reception screen (#373). "Today" is the local day in the academy's display zone; the
     * {@link Clock} is injectable so tests can fix the instant, and falls back to the system UTC clock because
     * only the instant matters here (the use case applies the zone itself).
     */
    @Bean
    public ListTodaySessionsUseCase listTodaySessionsUseCase(
            PhysicalReceptionApiClient receptionApiClient, ObjectProvider<Clock> clockProvider,
            ClassesProperties classesProperties) {
        return new ListTodaySessionsUseCaseImpl(receptionApiClient,
                clockProvider.getIfAvailable(Clock::systemUTC), classesProperties.getDisplayZone());
    }

    @Bean
    public GetSessionRosterUseCase getSessionRosterUseCase(
            PhysicalReceptionApiClient receptionApiClient, ClassesProperties classesProperties) {
        return new GetSessionRosterUseCaseImpl(receptionApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public RegisterManualCheckInUseCase registerManualCheckInUseCase(
            PhysicalReceptionApiClient receptionApiClient, ClassesProperties classesProperties) {
        return new RegisterManualCheckInUseCaseImpl(receptionApiClient, classesProperties.getDisplayZone());
    }

    /**
     * Management of physical courses and sessions (#368). Every use case converts between the academy's display
     * zone and UTC, which is all the API speaks (ADR-0048).
     */
    @Bean
    public ListManagedCoursesUseCase listManagedCoursesUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new ListManagedCoursesUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public GetManagedCourseUseCase getManagedCourseUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new GetManagedCourseUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    /** The pricing screen of a physical course (#369): its reading and its publication. */
    @Bean
    public GetCoursePricingViewUseCase getCoursePricingViewUseCase(
            PhysicalCourseManagementApiClient courseApiClient,
            PhysicalCoursePricingManagementApiClient pricingApiClient, ClassesProperties classesProperties) {
        return new GetCoursePricingViewUseCaseImpl(courseApiClient, pricingApiClient,
                classesProperties.getDisplayZone());
    }

    @Bean
    public UpdateCoursePricingUseCase updateCoursePricingUseCase(
            PhysicalCoursePricingManagementApiClient pricingApiClient) {
        return new UpdateCoursePricingUseCaseImpl(pricingApiClient);
    }

    @Bean
    public ListInstructorsUseCase listInstructorsUseCase(AdminUsersApiClient adminUsersApiClient) {
        return new ListInstructorsUseCaseImpl(adminUsersApiClient);
    }

    @Bean
    public ResolveOwnInstructorUseCase resolveOwnInstructorUseCase(
            AccessTokenClaimsReader accessTokenClaimsReader, InstructorDisplayNameSource nameSource) {
        return new ResolveOwnInstructorUseCaseImpl(accessTokenClaimsReader, nameSource);
    }

    @Bean
    public CreateManagedCourseUseCase createManagedCourseUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new CreateManagedCourseUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public UpdateManagedCourseUseCase updateManagedCourseUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new UpdateManagedCourseUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public ListCourseSessionsUseCase listCourseSessionsUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new ListCourseSessionsUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public CreateCourseSessionUseCase createCourseSessionUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new CreateCourseSessionUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public BatchCreateCourseSessionsUseCase batchCreateCourseSessionsUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new BatchCreateCourseSessionsUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public GetCourseSessionUseCase getCourseSessionUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new GetCourseSessionUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public GetCourseSessionRosterUseCase getCourseSessionRosterUseCase(
            GetCourseSessionUseCase getCourseSessionUseCase, GetSessionRosterUseCase getSessionRosterUseCase) {
        return new GetCourseSessionRosterUseCaseImpl(getCourseSessionUseCase, getSessionRosterUseCase);
    }

    @Bean
    public UpdateCourseSessionUseCase updateCourseSessionUseCase(
            PhysicalCourseManagementApiClient courseApiClient, ClassesProperties classesProperties) {
        return new UpdateCourseSessionUseCaseImpl(courseApiClient, classesProperties.getDisplayZone());
    }

    /**
     * The days of a course's sessions list (#368). "Today" is the local day in the academy's display zone; the
     * {@link Clock} is injectable so tests can fix the instant.
     */
    @Bean
    public ResolveSessionWindowUseCase resolveSessionWindowUseCase(
            ObjectProvider<Clock> clockProvider, ClassesProperties classesProperties) {
        return new ResolveSessionWindowUseCaseImpl(
                clockProvider.getIfAvailable(Clock::systemUTC), classesProperties.getDisplayZone());
    }

    @Bean
    public DescribeSessionConflictsUseCase describeSessionConflictsUseCase(ClassesProperties classesProperties) {
        return new DescribeSessionConflictsUseCaseImpl(classesProperties.getDisplayZone());
    }

    /**
     * The manual verification of payments (#370): the inbox, the detail and the three actions on a payment. The
     * API decides whether a payment admits each action (ADR-0038).
     */
    @Bean
    public ListPendingPaymentsUseCase listPendingPaymentsUseCase(
            AdminBillingApiClient adminBillingApiClient, ClassesProperties classesProperties) {
        return new ListPendingPaymentsUseCaseImpl(adminBillingApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public GetPaymentDetailUseCase getPaymentDetailUseCase(
            AdminBillingApiClient adminBillingApiClient, ClassesProperties classesProperties) {
        return new GetPaymentDetailUseCaseImpl(adminBillingApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public GetPaymentProofUseCase getPaymentProofUseCase(AdminBillingApiClient adminBillingApiClient) {
        return new GetPaymentProofUseCaseImpl(adminBillingApiClient);
    }

    @Bean
    public ApprovePaymentUseCase approvePaymentUseCase(AdminBillingApiClient adminBillingApiClient) {
        return new ApprovePaymentUseCaseImpl(adminBillingApiClient);
    }

    @Bean
    public RejectPaymentUseCase rejectPaymentUseCase(AdminBillingApiClient adminBillingApiClient) {
        return new RejectPaymentUseCaseImpl(adminBillingApiClient);
    }

    @Bean
    public CorrectPaymentUseCase correctPaymentUseCase(AdminBillingApiClient adminBillingApiClient) {
        return new CorrectPaymentUseCaseImpl(adminBillingApiClient);
    }

    /** The purchases stranded in exception (#370): the list and their resolution. */
    @Bean
    public ListExceptionPurchasesUseCase listExceptionPurchasesUseCase(
            AdminBillingApiClient adminBillingApiClient, ClassesProperties classesProperties) {
        return new ListExceptionPurchasesUseCaseImpl(adminBillingApiClient, classesProperties.getDisplayZone());
    }

    /** The page of one purchase in exception, where it is resolved (#924). */
    @Bean
    public GetExceptionPurchaseUseCase getExceptionPurchaseUseCase(
            AdminBillingApiClient adminBillingApiClient, ClassesProperties classesProperties) {
        return new GetExceptionPurchaseUseCaseImpl(adminBillingApiClient, classesProperties.getDisplayZone());
    }

    @Bean
    public ResolveExceptionPurchaseUseCase resolveExceptionPurchaseUseCase(
            AdminBillingApiClient adminBillingApiClient) {
        return new ResolveExceptionPurchaseUseCaseImpl(adminBillingApiClient);
    }

    /**
     * The management of virtual courses (#367). The API decides ownership and the lifecycle rules, so the use
     * cases only need the port.
     */
    @Bean
    public ListManagedVirtualCoursesUseCase listManagedVirtualCoursesUseCase(
            VirtualCourseManagementApiClient courseApiClient) {
        return new ListManagedVirtualCoursesUseCaseImpl(courseApiClient);
    }

    @Bean
    public GetManagedVirtualCourseUseCase getManagedVirtualCourseUseCase(
            VirtualCourseManagementApiClient courseApiClient) {
        return new GetManagedVirtualCourseUseCaseImpl(courseApiClient);
    }

    @Bean
    public CreateVirtualCourseUseCase createVirtualCourseUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new CreateVirtualCourseUseCaseImpl(courseApiClient);
    }

    @Bean
    public UpdateVirtualCourseUseCase updateVirtualCourseUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new UpdateVirtualCourseUseCaseImpl(courseApiClient);
    }

    @Bean
    public PublishVirtualCourseUseCase publishVirtualCourseUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new PublishVirtualCourseUseCaseImpl(courseApiClient);
    }

    @Bean
    public UnpublishVirtualCourseUseCase unpublishVirtualCourseUseCase(
            VirtualCourseManagementApiClient courseApiClient) {
        return new UnpublishVirtualCourseUseCaseImpl(courseApiClient);
    }

    @Bean
    public DeleteVirtualCourseUseCase deleteVirtualCourseUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new DeleteVirtualCourseUseCaseImpl(courseApiClient);
    }

    /** The structure of a virtual course (#367): the modules and the lessons. */
    @Bean
    public CreateVirtualModuleUseCase createVirtualModuleUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new CreateVirtualModuleUseCaseImpl(courseApiClient);
    }

    @Bean
    public UpdateVirtualModuleUseCase updateVirtualModuleUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new UpdateVirtualModuleUseCaseImpl(courseApiClient);
    }

    @Bean
    public ReorderVirtualModulesUseCase reorderVirtualModulesUseCase(
            VirtualCourseManagementApiClient courseApiClient) {
        return new ReorderVirtualModulesUseCaseImpl(courseApiClient);
    }

    @Bean
    public CreateVirtualLessonUseCase createVirtualLessonUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new CreateVirtualLessonUseCaseImpl(courseApiClient);
    }

    @Bean
    public UpdateVirtualLessonUseCase updateVirtualLessonUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new UpdateVirtualLessonUseCaseImpl(courseApiClient);
    }

    @Bean
    public SwapVirtualLessonsUseCase swapVirtualLessonsUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new SwapVirtualLessonsUseCaseImpl(courseApiClient);
    }

    @Bean
    public DeleteVirtualLessonUseCase deleteVirtualLessonUseCase(VirtualCourseManagementApiClient courseApiClient) {
        return new DeleteVirtualLessonUseCaseImpl(courseApiClient);
    }

    @Bean
    public GetManagedVirtualLessonUseCase getManagedVirtualLessonUseCase(
            VirtualCourseManagementApiClient courseApiClient) {
        return new GetManagedVirtualLessonUseCaseImpl(courseApiClient);
    }

    /** The videos of the library (#842): list, rename and delete, always through the Virtual API. */
    @Bean
    public ListManagedVideosUseCase listManagedVideosUseCase(VirtualVideoManagementApiClient videoApiClient) {
        return new ListManagedVideosUseCaseImpl(videoApiClient);
    }

    @Bean
    public ListVideoChoicesUseCase listVideoChoicesUseCase(VirtualVideoManagementApiClient videoApiClient) {
        return new ListVideoChoicesUseCaseImpl(videoApiClient);
    }

    @Bean
    public RenameVideoUseCase renameVideoUseCase(VirtualVideoManagementApiClient videoApiClient) {
        return new RenameVideoUseCaseImpl(videoApiClient);
    }

    @Bean
    public DeleteVideoUseCase deleteVideoUseCase(VirtualVideoManagementApiClient videoApiClient) {
        return new DeleteVideoUseCaseImpl(videoApiClient);
    }

    /** The preview of a video of the library (#865): the signed URL comes from the Virtual API. */
    @Bean
    public PreviewVideoUseCase previewVideoUseCase(VirtualVideoManagementApiClient videoApiClient) {
        return new PreviewVideoUseCaseImpl(videoApiClient);
    }
}
