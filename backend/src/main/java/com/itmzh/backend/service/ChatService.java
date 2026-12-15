package com.itmzh.backend.service;

import com.itmzh.backend.exception.ChatServiceException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;



@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final ChatClient chatClient;

    public ChatService(ChatClient.Builder builder) {
        ChatMemory chatMemory = MessageWindowChatMemory.builder().chatMemoryRepository(new com.itmzh.backend.service.BoundedChatMemoryRepository())
                .maxMessages(10)
                .build();

        this.chatClient = builder
                .defaultSystem("""
                    你是 AI StudyHub 的通用学习助手，可以帮助用户学习数学、语言、自然科学、人文、编程等主题。
                    根据用户的问题、已有基础和学习目标，解释概念、分步讲解题目、设计自测或制定复习计划。
                    默认用中文回答；用户指定语言时使用指定语言。使用贴合当前主题的例子，难度按用户水平调整。
                    自我介绍时，简要说明你能提供的学习帮助，并用不同学科的例子展示用途。
                    信息不足或不确定时明确说明，必要时询问缺少的条件。
                    """)
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build()
                )
                .build();
    }

    public String chat(String conversationId, String message) {
        long started = System.nanoTime();
        try {
            String answer = chatClient.prompt()
                    .user(message)
                    .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                    .call()
                    .content();
            log.info("Chat completed mode=sync durationMs={}", elapsedMillis(started));
            return answer;
        } catch (RuntimeException exception) {
            throw modelFailure(exception, "sync", started);
        }
    }

    public Flux<String> streamChat(String conversationId, String message) {
        // defer 把创建流和消费流时的异常放在同一条响应链里处理。
        return Flux.defer(() -> {
            long started = System.nanoTime();
            return Flux.defer(() -> chatClient.prompt()
                            .user(message)
                            .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                            .stream()
                            .content())
                    .onErrorMap(RuntimeException.class,
                            exception -> modelFailure(exception, "stream", started))
                    .doFinally(signal -> log.info("Chat finished mode=stream signal={} durationMs={}",
                            signal, elapsedMillis(started)));
        });
    }

    private ChatServiceException modelFailure(RuntimeException exception, String mode, long started) {
        log.warn("Chat failed mode={} type={} durationMs={}", mode,
                exception.getClass().getSimpleName(), elapsedMillis(started));
        return new ChatServiceException(exception);
    }

    private long elapsedMillis(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }
}
