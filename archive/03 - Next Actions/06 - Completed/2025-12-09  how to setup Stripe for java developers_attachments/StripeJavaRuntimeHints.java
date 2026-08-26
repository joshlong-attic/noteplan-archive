package com.stripe.spring.aot;

import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import org.springframework.aot.hint.TypeReference;

/**
 * Spring AOT RuntimeHints registrar for Stripe Java SDK to enable GraalVM native image compilation.
 * 
 * This registrar provides all the necessary hints for:
 * - Reflection access to Stripe model classes and their fields
 * - Resource access for Maven metadata and classpath resources
 * - Serialization hints for Gson usage
 * - Type adapter factories and custom serializers/deserializers
 * 
 * To use, add this to your Spring Boot application:
 * 
 * @ImportRuntimeHints(StripeJavaRuntimeHints.class)
 * @SpringBootApplication
 * public class MyApplication {
 *     // ...
 * }
 */
public class StripeJavaRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        registerStripeModelClasses(hints);
        registerGsonTypeAdapters(hints);
        registerResourceHints(hints);
        registerUtilityClasses(hints);
    }

    private void registerStripeModelClasses(RuntimeHints hints) {
        // Core StripeObject classes
        hints.reflection()
            .registerType(TypeReference.of("com.stripe.model.StripeObject"), 
                MemberCategory.DECLARED_FIELDS, 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.stripe.model.StripeActiveObject"), 
                MemberCategory.DECLARED_FIELDS, 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.stripe.model.StripeObjectInterface"), 
                MemberCategory.DECLARED_FIELDS, 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS);

        // Main Model Classes
        registerModelClass(hints, "com.stripe.model.Account");
        registerModelClass(hints, "com.stripe.model.AccountLink");
        registerModelClass(hints, "com.stripe.model.AccountSession");
        registerModelClass(hints, "com.stripe.model.Address");
        registerModelClass(hints, "com.stripe.model.ApplePayDomain");
        registerModelClass(hints, "com.stripe.model.Application");
        registerModelClass(hints, "com.stripe.model.ApplicationFee");
        registerModelClass(hints, "com.stripe.model.Balance");
        registerModelClass(hints, "com.stripe.model.BalanceSettings");
        registerModelClass(hints, "com.stripe.model.BalanceTransaction");
        registerModelClass(hints, "com.stripe.model.BankAccount");
        registerModelClass(hints, "com.stripe.model.Capability");
        registerModelClass(hints, "com.stripe.model.Card");
        registerModelClass(hints, "com.stripe.model.CashBalance");
        registerModelClass(hints, "com.stripe.model.Charge");
        registerModelClass(hints, "com.stripe.model.ConfirmationToken");
        registerModelClass(hints, "com.stripe.model.ConnectCollectionTransfer");
        registerModelClass(hints, "com.stripe.model.CountrySpec");
        registerModelClass(hints, "com.stripe.model.Coupon");
        registerModelClass(hints, "com.stripe.model.CreditNote");
        registerModelClass(hints, "com.stripe.model.CreditNoteLineItem");
        registerModelClass(hints, "com.stripe.model.Customer");
        registerModelClass(hints, "com.stripe.model.CustomerBalanceTransaction");
        registerModelClass(hints, "com.stripe.model.CustomerCashBalanceTransaction");
        registerModelClass(hints, "com.stripe.model.CustomerSession");
        registerModelClass(hints, "com.stripe.model.Discount");
        registerModelClass(hints, "com.stripe.model.Dispute");
        registerModelClass(hints, "com.stripe.model.EphemeralKey");
        registerModelClass(hints, "com.stripe.model.Event");
        registerModelClass(hints, "com.stripe.model.ExchangeRate");
        registerModelClass(hints, "com.stripe.model.ExpandableField");
        registerModelClass(hints, "com.stripe.model.FeeRefund");
        registerModelClass(hints, "com.stripe.model.File");
        registerModelClass(hints, "com.stripe.model.FileLink");
        registerModelClass(hints, "com.stripe.model.FundingInstructions");
        registerModelClass(hints, "com.stripe.model.Invoice");
        registerModelClass(hints, "com.stripe.model.InvoiceItem");
        registerModelClass(hints, "com.stripe.model.InvoiceLineItem");
        registerModelClass(hints, "com.stripe.model.InvoicePayment");
        registerModelClass(hints, "com.stripe.model.InvoiceRenderingTemplate");
        registerModelClass(hints, "com.stripe.model.LineItem");
        registerModelClass(hints, "com.stripe.model.LoginLink");
        registerModelClass(hints, "com.stripe.model.Mandate");
        registerModelClass(hints, "com.stripe.model.PaymentAttemptRecord");
        registerModelClass(hints, "com.stripe.model.PaymentIntent");
        registerModelClass(hints, "com.stripe.model.PaymentIntentAmountDetailsLineItem");
        registerModelClass(hints, "com.stripe.model.PaymentLink");
        registerModelClass(hints, "com.stripe.model.PaymentMethod");
        registerModelClass(hints, "com.stripe.model.PaymentMethodConfiguration");
        registerModelClass(hints, "com.stripe.model.PaymentMethodDomain");
        registerModelClass(hints, "com.stripe.model.PaymentRecord");
        registerModelClass(hints, "com.stripe.model.Payout");
        registerModelClass(hints, "com.stripe.model.Person");
        registerModelClass(hints, "com.stripe.model.Plan");
        registerModelClass(hints, "com.stripe.model.Price");
        registerModelClass(hints, "com.stripe.model.Product");
        registerModelClass(hints, "com.stripe.model.ProductFeature");
        registerModelClass(hints, "com.stripe.model.PromotionCode");
        registerModelClass(hints, "com.stripe.model.Quote");
        registerModelClass(hints, "com.stripe.model.Refund");
        registerModelClass(hints, "com.stripe.model.ReserveTransaction");
        registerModelClass(hints, "com.stripe.model.Review");
        registerModelClass(hints, "com.stripe.model.SetupAttempt");
        registerModelClass(hints, "com.stripe.model.SetupIntent");
        registerModelClass(hints, "com.stripe.model.ShippingDetails");
        registerModelClass(hints, "com.stripe.model.ShippingRate");
        registerModelClass(hints, "com.stripe.model.Source");
        registerModelClass(hints, "com.stripe.model.SourceMandateNotification");
        registerModelClass(hints, "com.stripe.model.SourceTransaction");
        registerModelClass(hints, "com.stripe.model.Subscription");
        registerModelClass(hints, "com.stripe.model.SubscriptionItem");
        registerModelClass(hints, "com.stripe.model.SubscriptionSchedule");
        registerModelClass(hints, "com.stripe.model.TaxCode");
        registerModelClass(hints, "com.stripe.model.TaxDeductedAtSource");
        registerModelClass(hints, "com.stripe.model.TaxId");
        registerModelClass(hints, "com.stripe.model.TaxRate");
        registerModelClass(hints, "com.stripe.model.Token");
        registerModelClass(hints, "com.stripe.model.Topup");
        registerModelClass(hints, "com.stripe.model.Transfer");
        registerModelClass(hints, "com.stripe.model.TransferReversal");
        registerModelClass(hints, "com.stripe.model.WebhookEndpoint");

        // Special Objects
        registerModelClass(hints, "com.stripe.model.StripeError");
        registerModelClass(hints, "com.stripe.model.StripeRawJsonObject");

        // Apps
        registerModelClass(hints, "com.stripe.model.apps.Secret");

        // Billing
        registerModelClass(hints, "com.stripe.model.billing.Alert");
        registerModelClass(hints, "com.stripe.model.billing.AlertTriggered");
        registerModelClass(hints, "com.stripe.model.billing.CreditBalanceSummary");
        registerModelClass(hints, "com.stripe.model.billing.CreditBalanceTransaction");
        registerModelClass(hints, "com.stripe.model.billing.CreditGrant");
        registerModelClass(hints, "com.stripe.model.billing.Meter");
        registerModelClass(hints, "com.stripe.model.billing.MeterEvent");
        registerModelClass(hints, "com.stripe.model.billing.MeterEventAdjustment");
        registerModelClass(hints, "com.stripe.model.billing.MeterEventSummary");

        // Billing Portal
        registerModelClass(hints, "com.stripe.model.billingportal.Configuration");
        registerModelClass(hints, "com.stripe.model.billingportal.Session");

        // Checkout
        registerModelClass(hints, "com.stripe.model.checkout.Session");

        // Climate
        registerModelClass(hints, "com.stripe.model.climate.Order");
        registerModelClass(hints, "com.stripe.model.climate.Product");
        registerModelClass(hints, "com.stripe.model.climate.Supplier");

        // Entitlements
        registerModelClass(hints, "com.stripe.model.entitlements.ActiveEntitlement");
        registerModelClass(hints, "com.stripe.model.entitlements.ActiveEntitlementSummary");
        registerModelClass(hints, "com.stripe.model.entitlements.Feature");

        // Financial Connections
        registerModelClass(hints, "com.stripe.model.financialconnections.Account");
        registerModelClass(hints, "com.stripe.model.financialconnections.AccountOwner");
        registerModelClass(hints, "com.stripe.model.financialconnections.AccountOwnership");
        registerModelClass(hints, "com.stripe.model.financialconnections.Session");
        registerModelClass(hints, "com.stripe.model.financialconnections.Transaction");

        // Forwarding
        registerModelClass(hints, "com.stripe.model.forwarding.Request");

        // Identity
        registerModelClass(hints, "com.stripe.model.identity.VerificationReport");
        registerModelClass(hints, "com.stripe.model.identity.VerificationSession");

        // Issuing
        registerModelClass(hints, "com.stripe.model.issuing.Authorization");
        registerModelClass(hints, "com.stripe.model.issuing.Card");
        registerModelClass(hints, "com.stripe.model.issuing.Cardholder");
        registerModelClass(hints, "com.stripe.model.issuing.Dispute");
        registerModelClass(hints, "com.stripe.model.issuing.PersonalizationDesign");
        registerModelClass(hints, "com.stripe.model.issuing.PhysicalBundle");
        registerModelClass(hints, "com.stripe.model.issuing.Token");
        registerModelClass(hints, "com.stripe.model.issuing.Transaction");

        // OAuth
        registerModelClass(hints, "com.stripe.model.oauth.DeauthorizedAccount");
        registerModelClass(hints, "com.stripe.model.oauth.OAuthError");
        registerModelClass(hints, "com.stripe.model.oauth.TokenResponse");

        // Radar
        registerModelClass(hints, "com.stripe.model.radar.EarlyFraudWarning");
        registerModelClass(hints, "com.stripe.model.radar.ValueList");
        registerModelClass(hints, "com.stripe.model.radar.ValueListItem");

        // Reporting
        registerModelClass(hints, "com.stripe.model.reporting.ReportRun");
        registerModelClass(hints, "com.stripe.model.reporting.ReportType");

        // Sigma
        registerModelClass(hints, "com.stripe.model.sigma.ScheduledQueryRun");

        // Tax
        registerModelClass(hints, "com.stripe.model.tax.Association");
        registerModelClass(hints, "com.stripe.model.tax.Calculation");
        registerModelClass(hints, "com.stripe.model.tax.CalculationLineItem");
        registerModelClass(hints, "com.stripe.model.tax.Registration");
        registerModelClass(hints, "com.stripe.model.tax.Settings");
        registerModelClass(hints, "com.stripe.model.tax.Transaction");
        registerModelClass(hints, "com.stripe.model.tax.TransactionLineItem");

        // Terminal
        registerModelClass(hints, "com.stripe.model.terminal.Configuration");
        registerModelClass(hints, "com.stripe.model.terminal.ConnectionToken");
        registerModelClass(hints, "com.stripe.model.terminal.Location");
        registerModelClass(hints, "com.stripe.model.terminal.OnboardingLink");
        registerModelClass(hints, "com.stripe.model.terminal.Reader");

        // Test Helpers
        registerModelClass(hints, "com.stripe.model.testhelpers.TestClock");

        // Treasury
        registerModelClass(hints, "com.stripe.model.treasury.CreditReversal");
        registerModelClass(hints, "com.stripe.model.treasury.DebitReversal");
        registerModelClass(hints, "com.stripe.model.treasury.FinancialAccount");
        registerModelClass(hints, "com.stripe.model.treasury.FinancialAccountFeatures");
        registerModelClass(hints, "com.stripe.model.treasury.InboundTransfer");
        registerModelClass(hints, "com.stripe.model.treasury.OutboundPayment");
        registerModelClass(hints, "com.stripe.model.treasury.OutboundTransfer");
        registerModelClass(hints, "com.stripe.model.treasury.ReceivedCredit");
        registerModelClass(hints, "com.stripe.model.treasury.ReceivedDebit");
        registerModelClass(hints, "com.stripe.model.treasury.Transaction");
        registerModelClass(hints, "com.stripe.model.treasury.TransactionEntry");

        // V2 Models
        registerModelClass(hints, "com.stripe.model.v2.DeletedObject");
        registerModelClass(hints, "com.stripe.model.v2.StripeDeletedObject");
        registerModelClass(hints, "com.stripe.model.v2.StripeCollection");
        registerModelClass(hints, "com.stripe.model.v2.billing.MeterEvent");
        registerModelClass(hints, "com.stripe.model.v2.billing.MeterEventAdjustment");
        registerModelClass(hints, "com.stripe.model.v2.billing.MeterEventSession");
        registerModelClass(hints, "com.stripe.model.v2.core.Event");
        registerModelClass(hints, "com.stripe.model.v2.core.EventDestination");
        registerModelClass(hints, "com.stripe.model.v2.core.EventNotification");
    }

    private void registerGsonTypeAdapters(RuntimeHints hints) {
        // Core Gson classes
        hints.reflection()
            .registerType(TypeReference.of("com.google.gson.Gson"), 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.google.gson.GsonBuilder"), 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.google.gson.JsonObject"), 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.google.gson.FieldNamingPolicy"), 
                MemberCategory.PUBLIC_FIELDS);

        // Stripe Type Adapters and Factories
        registerTypeAdapterClass(hints, "com.stripe.model.InstantSerializer");
        registerTypeAdapterClass(hints, "com.stripe.model.InstantDeserializer");
        registerTypeAdapterClass(hints, "com.stripe.model.ExpandableFieldSerializer");
        registerTypeAdapterClass(hints, "com.stripe.model.ExpandableFieldDeserializer");
        registerTypeAdapterClass(hints, "com.stripe.model.EphemeralKeyDeserializer");
        registerTypeAdapterClass(hints, "com.stripe.model.EventDataDeserializer");
        registerTypeAdapterClass(hints, "com.stripe.model.EventDataObjectDeserializer");
        registerTypeAdapterClass(hints, "com.stripe.model.EventRequestDeserializer");
        registerTypeAdapterClass(hints, "com.stripe.model.StripeRawJsonObjectDeserializer");
        registerTypeAdapterClass(hints, "com.stripe.model.StripeContextDeserializer");

        // Type Adapter Factories
        registerTypeAdapterClass(hints, "com.stripe.model.BalanceTransactionSourceTypeAdapterFactory");
        registerTypeAdapterClass(hints, "com.stripe.model.ExternalAccountTypeAdapterFactory");
        registerTypeAdapterClass(hints, "com.stripe.model.PaymentSourceTypeAdapterFactory");
        registerTypeAdapterClass(hints, "com.stripe.model.v2.EventTypeAdapterFactory");
        registerTypeAdapterClass(hints, "com.stripe.net.ApiResourceTypeAdapterFactoryProvider");
        registerTypeAdapterClass(hints, "com.stripe.net.StripeResponseGetterSettingTypeAdapterFactory");
        registerTypeAdapterClass(hints, "com.stripe.net.StripeCollectionItemTypeSettingFactory");

        // Event Class Lookups - these contain static maps used for dynamic deserialization
        hints.reflection()
            .registerType(TypeReference.of("com.stripe.model.EventDataClassLookup"), 
                MemberCategory.PUBLIC_FIELDS, MemberCategory.DECLARED_FIELDS)
            .registerType(TypeReference.of("com.stripe.model.v2.EventDataClassLookup"), 
                MemberCategory.PUBLIC_FIELDS, MemberCategory.DECLARED_FIELDS)
            .registerType(TypeReference.of("com.stripe.model.v2.EventNotificationClassLookup"), 
                MemberCategory.PUBLIC_FIELDS, MemberCategory.DECLARED_FIELDS);
    }

    private void registerResourceHints(RuntimeHints hints) {
        // Maven metadata for Gson version detection
        hints.resources()
            .registerPattern("META-INF/maven/com.google.code.gson/gson/pom.properties")
            .registerPattern("META-INF/maven/*/pom.properties")
            .registerPattern("META-INF/MANIFEST.MF");
    }

    private void registerUtilityClasses(RuntimeHints hints) {
        // Core API and networking classes
        hints.reflection()
            .registerType(TypeReference.of("com.stripe.net.ApiResource"), 
                MemberCategory.DECLARED_FIELDS,
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.stripe.net.HttpClient"), 
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.stripe.net.Webhook"), 
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.stripe.Stripe"), 
                MemberCategory.PUBLIC_FIELDS, MemberCategory.DECLARED_FIELDS);

        // Collection and pagination classes
        hints.reflection()
            .registerType(TypeReference.of("com.stripe.model.StripeCollection"), 
                MemberCategory.DECLARED_FIELDS, 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.stripe.model.StripeSearchResult"), 
                MemberCategory.DECLARED_FIELDS, 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS)
            .registerType(TypeReference.of("com.stripe.model.PagingIterator"), 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS);

        // Amount and common value objects
        hints.reflection()
            .registerType(TypeReference.of("com.stripe.v2.Amount"), 
                MemberCategory.DECLARED_FIELDS, 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS);

        // Event notification classes
        registerEventNotificationClass(hints, "com.stripe.events.UnknownEventNotification");
        registerEventNotificationClass(hints, "com.stripe.events.V1BillingMeterErrorReportTriggeredEvent");
        registerEventNotificationClass(hints, "com.stripe.events.V1BillingMeterErrorReportTriggeredEventNotification");
        registerEventNotificationClass(hints, "com.stripe.events.V1BillingMeterNoMeterFoundEvent");
        registerEventNotificationClass(hints, "com.stripe.events.V2CoreEventDestinationPingEvent");

        // ThreadLocalRandom for HTTP client jitter calculations
        hints.reflection()
            .registerType(TypeReference.of("java.util.concurrent.ThreadLocalRandom"), 
                MemberCategory.INVOKE_DECLARED_METHODS);
    }

    private void registerModelClass(RuntimeHints hints, String className) {
        hints.reflection()
            .registerType(TypeReference.of(className), 
                MemberCategory.DECLARED_FIELDS, 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS);
        
        // Register for serialization
        hints.serialization().registerType(TypeReference.of(className));
    }

    private void registerTypeAdapterClass(RuntimeHints hints, String className) {
        hints.reflection()
            .registerType(TypeReference.of(className), 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS);
    }

    private void registerEventNotificationClass(RuntimeHints hints, String className) {
        hints.reflection()
            .registerType(TypeReference.of(className), 
                MemberCategory.DECLARED_FIELDS, 
                MemberCategory.INVOKE_DECLARED_CONSTRUCTORS,
                MemberCategory.INVOKE_DECLARED_METHODS);
    }
}