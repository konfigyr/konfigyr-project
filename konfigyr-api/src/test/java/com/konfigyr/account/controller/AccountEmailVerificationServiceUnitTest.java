package com.konfigyr.account.controller;

import com.konfigyr.account.Account;
import com.konfigyr.mail.Mail;
import com.konfigyr.mail.Mailer;
import com.konfigyr.test.TestAccounts;
import com.konfigyr.token.TokenBlueprint;
import com.konfigyr.token.TokenStore;
import com.konfigyr.token.TokenStoreException;
import com.konfigyr.token.UnknownTokenException;
import org.jooq.DSLContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Duration;
import java.util.Optional;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountEmailVerificationServiceUnitTest {

	final Account account = TestAccounts.john().build();

	@Mock
	DSLContext context;

	@Mock
	Mailer mailer;

	@Mock
	TokenStore tokens;

	@Mock
	ApplicationEventPublisher publisher;

	@Captor
	ArgumentCaptor<Consumer<TokenBlueprint.Builder>> blueprint;

	@Captor
	ArgumentCaptor<Mail> mail;

	AccountEmailVerificationService service;

	@BeforeEach
	void setup() {
		service = new AccountEmailVerificationService(
				context, mailer, tokens, publisher, new AccountEmailVerificationProperties()
		);
	}

	@Test
	@DisplayName("should fail to issue verification code when the token store fails")
	void issueWithTokenStoreFailure() {
		doThrow(new TokenStoreException("Signing keys are not available")).when(tokens).issue(anyBlueprint());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.issue(account, "john-doe@konfigyr.com"))
				.withMessageContaining("Token store failed to issue the email verification token")
				.returns(AccountEmailVerificationException.ErrorCode.TOKEN_STORE_ERROR, AccountEmailVerificationException::getCode)
				.withCauseInstanceOf(TokenStoreException.class);

		verifyNoInteractions(mailer);
	}

	@Test
	@DisplayName("should fail to update email address when the token store fails")
	void verifyWithTokenStoreFailure() {
		doThrow(new TokenStoreException("Signing keys are not available")).when(tokens).peek(any(), any());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.verify(account, "verification-token", "123456"))
				.withMessageContaining("unexpected token store error")
				.returns(AccountEmailVerificationException.ErrorCode.TOKEN_STORE_ERROR, AccountEmailVerificationException::getCode)
				.withCauseInstanceOf(TokenStoreException.class);

		verify(tokens, never()).redeem(any(), any());
	}

	@Test
	@DisplayName("should fail to update email address when the token store fails to redeem the token")
	void verifyWithRedeemFailure() {
		final String code = issueVerification();

		doThrow(new TokenStoreException("Signing keys are not available")).when(tokens).redeem(any(), any());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.verify(account, "verification-token", code))
				.withMessageContaining("unexpected token store error")
				.returns(AccountEmailVerificationException.ErrorCode.TOKEN_STORE_ERROR, AccountEmailVerificationException::getCode)
				.withCauseInstanceOf(TokenStoreException.class);

		verifyNoInteractions(publisher);
	}

	@Test
	@DisplayName("should fail to update email address when the token is redeemed after it was peeked")
	void verifyRedeemedConcurrently() {
		final String code = issueVerification();

		doThrow(new UnknownTokenException("Token is not active")).when(tokens).redeem(any(), any());

		assertThatExceptionOfType(AccountEmailVerificationException.class)
				.isThrownBy(() -> service.verify(account, "verification-token", code))
				.returns(AccountEmailVerificationException.ErrorCode.INVALID_VERIFICATION_CODE, AccountEmailVerificationException::getCode)
				.withCauseInstanceOf(UnknownTokenException.class);

		verifyNoInteractions(publisher);
	}

	/**
	 * Issues a verification with the mocked token store and makes it return the stored payload on peek.
	 *
	 * @return the one-time password that was sent in the verification mail
	 */
	private String issueVerification() {
		doReturn("verification-token").when(tokens).issue(anyBlueprint());

		service.issue(account, "john-doe@konfigyr.com");

		verify(tokens).issue(blueprint.capture());
		verify(mailer).send(mail.capture());

		final TokenBlueprint.Builder builder = TokenBlueprint.builder().expiry(Duration.ofMinutes(5));
		blueprint.getValue().accept(builder);

		doReturn(Optional.of(builder.build().value())).when(tokens).peek(eq("email-verification"), any());

		return mail.getValue().attributes().get("code").toString();
	}

	private static Consumer<TokenBlueprint.Builder> anyBlueprint() {
		return any();
	}

}
