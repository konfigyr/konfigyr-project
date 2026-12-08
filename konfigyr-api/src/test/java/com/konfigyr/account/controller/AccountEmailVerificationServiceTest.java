package com.konfigyr.account.controller;

import com.konfigyr.account.Account;
import com.konfigyr.account.AccountEvent;
import com.konfigyr.entity.EntityEvent;
import com.konfigyr.mail.Mail;
import com.konfigyr.mail.Recipient;
import com.konfigyr.mail.test.MailAssert;
import com.konfigyr.test.AbstractIntegrationTest;
import com.konfigyr.test.TestAccounts;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.jooq.DSLContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.junit.jupiter.MockitoExtension;
import com.konfigyr.token.TokenStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.MailSendException;
import org.springframework.modulith.test.AssertablePublishedEvents;
import org.springframework.modulith.test.PublishedEventsExtension;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;

import static com.konfigyr.data.tables.TokenStore.TOKEN_STORE;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith({ MockitoExtension.class, PublishedEventsExtension.class })
class AccountEmailVerificationServiceTest extends AbstractIntegrationTest {

	final Account account = TestAccounts.john().build();

	@Captor
	ArgumentCaptor<Mail> captor;

	@Autowired
	TokenStore tokens;

	@Autowired
	DSLContext context;

	@Autowired
	AccountEmailVerificationService service;

	@Autowired
	AccountEmailVerificationProperties properties;

	@AfterEach
	void cleanup() {
		properties.setExpiration(Duration.ofMinutes(5));
	}

	@Test
	@Transactional
	@DisplayName("should verify and update account email address using the token store and OTP")
	void update(AssertablePublishedEvents events) {
		final var token = service.issue(account, "john-doe@konfigyr.com");

		assertThat(token)
				.isNotBlank();

		verify(mailer).send(captor.capture());

		MailAssert.assertThat(captor.getValue())
				.hasSubject("mail.email-verification.subject")
				.hasTemplate("mail/email-verification")
				.hasRecipients(Recipient.to("john-doe@konfigyr.com"))
				.hasAttribute("expiration", 5L)
				.hasAttributeSatisfying("code", code -> assertThat(code)
						.isNotNull()
						.asInstanceOf(InstanceOfAssertFactories.STRING)
						.hasSize(6)
				);

		assertThat(service.verify(account, token, captor.getValue().attributes().get("code").toString()))
				.isNotNull()
				.returns(account.id(), Account::id)
				.returns("john-doe@konfigyr.com", Account::email);

		events.assertThat()
				.contains(AccountEvent.Updated.class)
				.matchingValue(EntityEvent::id, account.id());
	}

	@Test
	@Transactional
	@DisplayName("should store only the SHA-256 digest of the verification code in the token store")
	void storeCodeDigest() {
		service.issue(account, "john-doe@konfigyr.com");
		verify(mailer).send(captor.capture());

		final var code = captor.getValue().attributes().get("code").toString();
		final var payload = context.select(TOKEN_STORE.PAYLOAD).from(TOKEN_STORE).fetchOne(TOKEN_STORE.PAYLOAD);

		assertThat(payload).isNotNull();
		assertThat(payload.data())
				.doesNotContain("\"" + code + "\"")
				.containsPattern("\"code\": \"[0-9a-f]{64}\"");
	}

	@Test
	@DisplayName("should fail to issue verification code for same email address")
	void assertDifferentAddress() {
		assertThatIllegalStateException()
				.isThrownBy(() -> service.issue(account, account.email()))
				.withMessageContaining("email addresses are the same");
	}

	@Test
	@DisplayName("should fail to issue verification code for email address that is used by a different account")
	void assertAddressNotInUse() {
		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.issue(account, "jane.doe@konfigyr.com"))
				.withMessageContaining("Attempted to use an email address that is already in use by another account")
				.returns(AccountEmailVerificationException.ErrorCode.EMAIL_UNAVAILABLE, AccountEmailVerificationException::getCode)
				.withNoCause();
	}

	@Test
	@DisplayName("should fail to issue verification code for invalid expiration")
	void issueWithInvalidExpiration() {
		properties.setExpiration(Duration.ofMinutes(5).negated());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.issue(account, "john-doe@konfigyr.com"))
				.withMessageContaining("Unexpected error occurred while issuing verification token")
				.returns(AccountEmailVerificationException.ErrorCode.TOKEN_STORE_ERROR, AccountEmailVerificationException::getCode)
				.withCauseInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("should fail to issue verification code due to SMTP connectivity issue")
	void issueWithMailerConnection() {
		doThrow(MailSendException.class).when(mailer).send(any());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.issue(account, "john-doe@konfigyr.com"))
				.withMessageContaining("Mailer failed to prepare or send the email verification mail message")
				.returns(AccountEmailVerificationException.ErrorCode.MAILER_ERROR, AccountEmailVerificationException::getCode)
				.withCauseInstanceOf(MailSendException.class);
	}

	@Test
	@DisplayName("should fail to issue verification code due to mailer runtime errors")
	void issueWithMailerRuntimeErrors() {
		doThrow(RuntimeException.class).when(mailer).send(any());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.issue(account, "john-doe@konfigyr.com"))
				.withMessageContaining("Unexpected error occurred while sending email verification mail message")
				.returns(AccountEmailVerificationException.ErrorCode.MAILER_ERROR, AccountEmailVerificationException::getCode)
				.withCauseInstanceOf(RuntimeException.class);
	}

	@Test
	@DisplayName("should fail to update email address due to invalid verification token")
	void invalidVerificationToken() {
		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.verify(account, "verification-token", "123456"))
				.withMessageContaining("Failed to update account email address due to invalid or expired email verification token")
				.returns(AccountEmailVerificationException.ErrorCode.INVALID_VERIFICATION_CODE, AccountEmailVerificationException::getCode)
				.withNoCause();
	}

	@Test
	@Transactional
	@DisplayName("should fail to update email address using a token that was issued for a different type")
	void invalidVerificationTokenType() {
		final var token = tokens.issue(builder -> builder
				.type("other")
				.value("payload")
				.expiry(Duration.ofMinutes(5))
		);

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.verify(account, token, "123456"))
				.returns(AccountEmailVerificationException.ErrorCode.INVALID_VERIFICATION_CODE, AccountEmailVerificationException::getCode)
				.withNoCause();
	}

	@Test
	@Transactional
	@DisplayName("should not allow the same verification token to be used twice")
	void verifyTokenOnlyOnce() {
		final var token = service.issue(account, "john-doe@konfigyr.com");
		verify(mailer).send(captor.capture());

		final var code = captor.getValue().attributes().get("code").toString();

		assertThat(service.verify(account, token, code)).returns("john-doe@konfigyr.com", Account::email);

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.verify(account, token, code))
				.returns(AccountEmailVerificationException.ErrorCode.INVALID_VERIFICATION_CODE, AccountEmailVerificationException::getCode);
	}

	@Test
	@Transactional
	@DisplayName("should fail to update email address for a token that was issued to a different account")
	void verifyTokenOfDifferentAccount() {
		final var token = service.issue(account, "john-doe@konfigyr.com");
		verify(mailer).send(captor.capture());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.verify(TestAccounts.jane().build(), token,
						captor.getValue().attributes().get("code").toString()))
				.withMessageContaining("invalid email verification code")
				.returns(AccountEmailVerificationException.ErrorCode.INVALID_VERIFICATION_CODE, AccountEmailVerificationException::getCode);
	}

	@Test
	@DisplayName("should fail to update email address due to invalid verification code")
	@Transactional
	void invalidVerificationCode() {
		final var token = service.issue(account, "john-doe@konfigyr.com");
		verify(mailer).send(captor.capture());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.verify(account, token, "123456"))
				.withMessageContaining("Failed to update account email address due to invalid email verification code")
				.returns(AccountEmailVerificationException.ErrorCode.INVALID_VERIFICATION_CODE, AccountEmailVerificationException::getCode)
				.withNoCause();

		assertThat(service.verify(account, token, captor.getValue().attributes().get("code").toString()))
				.returns("john-doe@konfigyr.com", Account::email);
	}

}
