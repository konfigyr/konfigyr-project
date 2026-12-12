package com.konfigyr.account.controller;

import com.konfigyr.account.Account;
import com.konfigyr.account.AccountEvent;
import com.konfigyr.entity.EntityId;
import com.konfigyr.mail.Mail;
import com.konfigyr.mail.Mailer;
import com.konfigyr.token.TokenStore;
import com.konfigyr.token.TokenStoreException;
import com.konfigyr.token.UnknownTokenException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.DecoderException;
import org.apache.commons.codec.binary.Hex;
import org.apache.commons.codec.digest.DigestUtils;
import org.jooq.DSLContext;
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.jspecify.annotations.NonNull;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.Objects;

import static com.konfigyr.account.controller.AccountEmailVerificationException.ErrorCode.*;
import static com.konfigyr.data.tables.Accounts.ACCOUNTS;

@Slf4j
@Component
@EnableConfigurationProperties(AccountEmailVerificationProperties.class)
class AccountEmailVerificationService {

	private static final Marker MARKER = MarkerFactory.getMarker("ACCOUNT_EMAIL_VERIFICATION");
	private static final String TOKEN_TYPE = "email-verification";

	private final Mailer mailer;
	private final DSLContext context;
	private final TokenStore tokens;
	private final ApplicationEventPublisher eventPublisher;
	private final AccountEmailVerificationProperties properties;

	@Autowired
	AccountEmailVerificationService(
			DSLContext context,
			Mailer mailer,
			TokenStore tokens,
			ApplicationEventPublisher eventPublisher,
			AccountEmailVerificationProperties properties
	) {
		this.mailer = mailer;
		this.context = context;
		this.tokens = tokens;
		this.properties = properties;
		this.eventPublisher = eventPublisher;
	}

	/**
	 * Generates a one-time password {@code OTP} that should be sent to the given email address in order to verify
	 * if the person behind the user account is really the email address owner.
	 * <p>
	 * This method would return a signed token key, issued by the {@link TokenStore}, that <strong>must</strong> be
	 * sent along with the issued {@code OTP} to verify the email address.
	 *
	 * @param account account that initiates the email verification process, can't be {@literal null}.
	 * @param email email address to be verified, can't be {@literal null}.
	 * @return verification token, never {@literal null}.
	 */
	@NonNull
	@Transactional(label = "account-email-verification.issue")
	String issue(@NonNull Account account, @NonNull String email) {
		Assert.hasText(email, "email address must not be empty");
		Assert.state(!account.email().equalsIgnoreCase(email), "email addresses are the same");

		if (context.fetchExists(ACCOUNTS, ACCOUNTS.EMAIL.equalIgnoreCase(email))) {
			throw new AccountEmailVerificationException(EMAIL_UNAVAILABLE,
					"Attempted to use an email address that is already in use by another account");
		}

		log.debug(MARKER, "Attempting to issue email verification mail for Account({})", account.id());

		final String otp = generateOtp();
		final String token;

		try {
			token = tokens.issue(builder -> builder
					.type(TOKEN_TYPE)
					.value(new Verification(account.id(), email.toLowerCase(), DigestUtils.sha256Hex(otp)))
					.expiry(properties.getExpiration())
			);
		} catch (TokenStoreException ex) {
			throw new AccountEmailVerificationException(TOKEN_STORE_ERROR,
					"Token store failed to issue the email verification token", ex);
		} catch (Exception ex) {
			throw new AccountEmailVerificationException(TOKEN_STORE_ERROR,
					"Unexpected error occurred while issuing verification token", ex);
		}

		try {
			final Mail mail = Mail.builder()
					.subject("mail.email-verification.subject")
					.template("mail/email-verification")
					.to(email.toLowerCase())
					.attribute("code", otp)
					.attribute("expiration", properties.getExpiration().toMinutes())
					.build();

			mailer.send(mail);
		} catch (MailException ex) {
			throw new AccountEmailVerificationException(MAILER_ERROR,
					"Mailer failed to prepare or send the email verification mail message", ex);
		} catch (Exception ex) {
			throw new AccountEmailVerificationException(MAILER_ERROR,
					"Unexpected error occurred while sending email verification mail message", ex);
		}

		log.info(MARKER, "Account email verification code has been sent to Account({})", account.id());

		return token;
	}

	/**
	 * Attempts to verify the issued one-time password {@code OTP} and the verification token and update
	 * the {@link Account} with the new email address.
	 * <p>
	 * This method peeks the verification token, checks that it was issued to the given account and compares
	 * the digest of the submitted OTP to the digest that is stored with the token in constant time.
	 * <p>
	 * The token is redeemed only when the OTP matches. A mistyped code does not invalidate the token.
	 * <p>
	 * When verification is successful, this method would return the {@link Account} with the email address
	 * that received the {@code OTP}.
	 *
	 * @param account account to be updated, can't be {@literal null}.
	 * @param token issued verification token, can't be {@literal null}.
	 * @param code issued one-time password, can't be {@literal null}.
	 * @return update account information, never {@literal null}.
	 */
	@Transactional(label = "account-email-verification.update")
	Account verify(@NonNull Account account, @NonNull String token, @NonNull String code) {
		Assert.hasText(token, "Verification token must not be empty");
		Assert.hasText(code, "Verification code must not be empty");

		log.debug(MARKER, "Attempting to verify email verification that was sent to Account({})", account.id());

		final Verification verification;

		try {
			verification = tokens.<Verification>peek(TOKEN_TYPE, token).orElse(null);
		} catch (TokenStoreException ex) {
			throw new AccountEmailVerificationException(TOKEN_STORE_ERROR,
					"Failed to update account email address due to an unexpected token store error", ex);
		}

		if (verification == null) {
			throw new AccountEmailVerificationException(INVALID_VERIFICATION_CODE,
					"Failed to update account email address due to invalid or expired email verification token");
		}

		if (!verification.matches(account.id()) || !verification.matches(code)) {
			throw new AccountEmailVerificationException(INVALID_VERIFICATION_CODE,
					"Failed to update account email address due to invalid email verification code");
		}

		try {
			tokens.redeem(TOKEN_TYPE, token);
		} catch (UnknownTokenException ex) {
			throw new AccountEmailVerificationException(INVALID_VERIFICATION_CODE,
					"Failed to update account email address due to invalid or expired email verification token", ex);
		} catch (TokenStoreException ex) {
			throw new AccountEmailVerificationException(TOKEN_STORE_ERROR,
					"Failed to update account email address due to an unexpected token store error", ex);
		}

		context.update(ACCOUNTS)
				.set(ACCOUNTS.EMAIL, verification.email())
				.set(ACCOUNTS.UPDATED_AT, OffsetDateTime.now())
				.where(ACCOUNTS.ID.eq(account.id().get()))
				.execute();

		eventPublisher.publishEvent(new AccountEvent.Updated(account.id()));

		log.info(MARKER, "Successfully updated email address for an Account({})", account.id());

		return Account.builder(account)
				.email(verification.email())
				.updatedAt(OffsetDateTime.now())
				.build();
	}

	private String generateOtp() {
		final SecureRandom random = new SecureRandom();
		StringBuilder otp = new StringBuilder();
		for (int i = 0; i < properties.getDigits(); i++) {
			otp.append(random.nextInt(10));
		}
		return otp.toString();
	}

	/**
	 * Payload that is stored with the email verification token.
	 *
	 * @param account identifier of the account that requested the email address change
	 * @param email the new email address that is being verified
	 * @param code the SHA-256 digest of the one-time password that was sent to the new email address
	 */
	record Verification(EntityId account, String email, String code) {

		boolean matches(EntityId expected) {
			return Objects.equals(account, expected);
		}

		boolean matches(String expected) {
			try {
				return MessageDigest.isEqual(
						DigestUtils.sha256(expected),
						Hex.decodeHex(code)
				);
			} catch (DecoderException e) {
				return false;
			}
		}

	}

}
