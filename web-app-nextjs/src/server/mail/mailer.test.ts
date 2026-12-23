import { describe, expect, it } from "vitest";
import { smtpTransportOptions } from "./mailer";

const base = {
  MAIL_HOST: "localhost",
  MAIL_PORT: 1025,
  MAIL_SMTP_AUTH: false,
  MAIL_SMTP_STARTTLS: false,
  MAIL_FROM: "no-reply@pequenos-passos.app",
};

describe("smtpTransportOptions", () => {
  it("keeps MailHog working: no authentication and no TLS requirement", () => {
    expect(smtpTransportOptions(base)).toMatchObject({ secure: false, requireTLS: false, auth: undefined });
  });

  it("requires STARTTLS before authenticating on port 587", () => {
    const options = smtpTransportOptions({
      ...base,
      MAIL_PORT: 587,
      MAIL_SMTP_AUTH: true,
      MAIL_SMTP_STARTTLS: true,
      MAIL_USERNAME: "user",
      MAIL_PASSWORD: "pass",
    });
    expect(options).toMatchObject({ secure: false, requireTLS: true, auth: { user: "user", pass: "pass" } });
  });

  it("uses implicit TLS on port 465", () => {
    expect(smtpTransportOptions({ ...base, MAIL_PORT: 465, MAIL_SMTP_AUTH: true })).toMatchObject({ secure: true, requireTLS: false });
  });
});
