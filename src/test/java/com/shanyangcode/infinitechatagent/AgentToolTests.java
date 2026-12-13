package com.shanyangcode.infinitechatagent;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.shanyangcode.infinitechatagent.tool.EmailTool;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

class AgentToolTests {
  @Test
  void emailToolBuildsExpectedBusinessMessageWithoutSendingMail() {
    var sender = mock(JavaMailSender.class);
    var tool = new EmailTool();
    ReflectionTestUtils.setField(tool, "mailSender", sender);
    ReflectionTestUtils.setField(tool, "fromEmail", "sender@example.invalid");
    assertThat(tool.sendEmail("recipient@example.invalid", "subject", "body")).contains("成功");
    var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
    verify(sender).send(message.capture());
    assertThat(message.getValue().getFrom()).isEqualTo("sender@example.invalid");
    assertThat(message.getValue().getTo()).containsExactly("recipient@example.invalid");
    assertThat(message.getValue().getText()).isEqualTo("body");
  }
}
