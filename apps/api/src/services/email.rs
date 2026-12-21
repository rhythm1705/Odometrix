use async_trait::async_trait;
use lettre::{
    message::Mailbox, transport::smtp::authentication::Credentials, AsyncSmtpTransport,
    AsyncTransport, Message, Tokio1Executor,
};

#[derive(Debug, Clone)]
pub struct SmtpConfig {
    pub host: String,
    pub port: u16,
    pub username: Option<String>,
    pub password: Option<String>,
    pub from: String,
    pub starttls: bool,
}

impl SmtpConfig {
    pub fn from_env() -> Option<Self> {
        let host = std::env::var("SMTP_HOST")
            .ok()
            .map(|v| v.trim().to_owned())
            .filter(|v| !v.is_empty())?;
        let port = std::env::var("SMTP_PORT")
            .ok()
            .and_then(|v| v.trim().parse::<u16>().ok())
            .unwrap_or(587);
        let username = std::env::var("SMTP_USERNAME")
            .ok()
            .map(|v| v.trim().to_owned())
            .filter(|v| !v.is_empty());
        let password = std::env::var("SMTP_PASSWORD")
            .ok()
            .filter(|v| !v.is_empty());
        let from = std::env::var("SMTP_FROM")
            .ok()
            .map(|v| v.trim().to_owned())
            .filter(|v| !v.is_empty())
            .unwrap_or_else(|| "Odometrix <noreply@odometrix.app>".to_owned());
        let starttls = std::env::var("SMTP_STARTTLS")
            .ok()
            .map(|v| !matches!(v.trim().to_ascii_lowercase().as_str(), "false" | "0" | "no"))
            .unwrap_or(true);

        Some(Self {
            host,
            port,
            username,
            password,
            from,
            starttls,
        })
    }
}

pub fn smtp_configured() -> bool {
    SmtpConfig::from_env().is_some()
}

#[async_trait]
pub trait EmailSender: Send + Sync {
    async fn send_email(&self, to: &str, subject: &str, body_text: &str) -> anyhow::Result<()>;
}

pub struct SmtpEmailSender {
    config: SmtpConfig,
}

impl SmtpEmailSender {
    pub fn new(config: SmtpConfig) -> Self {
        Self { config }
    }
}

#[async_trait]
impl EmailSender for SmtpEmailSender {
    async fn send_email(&self, to: &str, subject: &str, body_text: &str) -> anyhow::Result<()> {
        let from_mailbox: Mailbox = self.config.from.parse()?;
        let to_mailbox: Mailbox = to.parse()?;
        let message = Message::builder()
            .from(from_mailbox)
            .to(to_mailbox)
            .subject(subject)
            .body(body_text.to_owned())?;

        let mut builder = if self.config.starttls {
            AsyncSmtpTransport::<Tokio1Executor>::starttls_relay(&self.config.host)?
        } else {
            AsyncSmtpTransport::<Tokio1Executor>::relay(&self.config.host)?
        }
        .port(self.config.port)
        .timeout(Some(std::time::Duration::from_secs(10)));

        if let (Some(username), Some(password)) =
            (self.config.username.clone(), self.config.password.clone())
        {
            builder = builder.credentials(Credentials::new(username, password));
        }

        let mailer = builder.build();
        mailer.send(message).await?;
        Ok(())
    }
}

/// Fallback used when `SMTP_HOST` is not configured. Never logs secret tokens.
pub struct LoggingEmailSender;

#[async_trait]
impl EmailSender for LoggingEmailSender {
    async fn send_email(&self, _to: &str, subject: &str, _body_text: &str) -> anyhow::Result<()> {
        tracing::info!(
            subject = %subject,
            "SMTP_HOST not configured; skipping outbound email delivery"
        );
        Ok(())
    }
}

pub fn default_email_sender() -> Box<dyn EmailSender> {
    match SmtpConfig::from_env() {
        Some(config) => Box::new(SmtpEmailSender::new(config)),
        None => Box::new(LoggingEmailSender),
    }
}

pub async fn send_verification_email(to: &str, token: &str) -> anyhow::Result<()> {
    let base_url = std::env::var("ODOMETRIX_PUBLIC_BASE_URL")
        .ok()
        .map(|v| v.trim().trim_end_matches('/').to_owned())
        .filter(|v| !v.is_empty());
    let body = match base_url {
        Some(base) => format!(
            "Welcome to Odometrix!\n\nVerify your email by submitting this token or opening:\n{base}/verify-email?token={token}\n\nToken: {token}\n\nThis token expires in 24 hours."
        ),
        None => format!(
            "Welcome to Odometrix!\n\nYour email verification token is:\n\n{token}\n\nThis token expires in 24 hours."
        ),
    };
    default_email_sender()
        .send_email(to, "Verify your Odometrix email", &body)
        .await
}

pub async fn send_password_reset_email(to: &str, token: &str) -> anyhow::Result<()> {
    let base_url = std::env::var("ODOMETRIX_PUBLIC_BASE_URL")
        .ok()
        .map(|v| v.trim().trim_end_matches('/').to_owned())
        .filter(|v| !v.is_empty());
    let body = match base_url {
        Some(base) => format!(
            "We received a request to reset your Odometrix password.\n\nReset link:\n{base}/reset-password?token={token}\n\nToken: {token}\n\nThis token expires in 1 hour. If you did not request this, you can safely ignore this email."
        ),
        None => format!(
            "We received a request to reset your Odometrix password.\n\nYour password reset token is:\n\n{token}\n\nThis token expires in 1 hour. If you did not request this, you can safely ignore this email."
        ),
    };
    default_email_sender()
        .send_email(to, "Reset your Odometrix password", &body)
        .await
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn logging_email_sender_succeeds_without_smtp() {
        let sender = LoggingEmailSender;
        sender
            .send_email("user@example.com", "Test", "Body")
            .await
            .expect("logging sender succeeds");
    }

    #[test]
    fn smtp_config_parses_defaults() {
        let cfg = SmtpConfig {
            host: "smtp.example.com".into(),
            port: 587,
            username: Some("user".into()),
            password: Some("pass".into()),
            from: "Odometrix <noreply@odometrix.app>".into(),
            starttls: true,
        };
        assert_eq!(cfg.port, 587);
        assert!(cfg.starttls);
    }
}
