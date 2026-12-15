package com.itmzh.backend.service;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import java.util.*;
/** 单进程内存：最多200个会话，闲置2小时过期。重启丢失。 */
public class BoundedChatMemoryRepository implements ChatMemoryRepository {
    private record Entry(long touched,List<Message> messages) {}
    private final LinkedHashMap<String,Entry> entries=new LinkedHashMap<>(16,.75f,true);
    private void expire(){long cutoff=System.currentTimeMillis()-7200000;entries.entrySet().removeIf(e->e.getValue().touched()<cutoff);}
    public synchronized List<String> findConversationIds(){expire();return List.copyOf(entries.keySet());}
    public synchronized List<Message> findByConversationId(String id){expire();var e=entries.get(id);return e==null?List.of():e.messages();}
    public synchronized void saveAll(String id,List<Message> messages){expire();entries.put(id,new Entry(System.currentTimeMillis(),List.copyOf(messages)));while(entries.size()>200)entries.remove(entries.keySet().iterator().next());}
    public synchronized void deleteByConversationId(String id){entries.remove(id);}
}
