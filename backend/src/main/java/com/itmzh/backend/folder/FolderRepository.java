package com.itmzh.backend.folder;
import org.springframework.stereotype.Repository;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import java.util.*;
import java.time.OffsetDateTime;
import static com.itmzh.backend.folder.FolderData.*;
@Repository
public class FolderRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public FolderRepository(NamedParameterJdbcTemplate jdbc){this.jdbc=jdbc;}
    public List<FolderView> list(){return jdbc.query("""
        SELECT f.*,count(d.id) AS document_count,count(d.id) FILTER (WHERE d.status='READY') AS ready_count
        FROM document_folders f LEFT JOIN documents d ON d.folder_id=f.id
        GROUP BY f.id ORDER BY lower(f.name),f.id
        """,Map.of(),(rs,n)->new FolderView(rs.getObject("id",UUID.class),rs.getString("name"),rs.getObject("parent_id",UUID.class),rs.getLong("document_count"),rs.getLong("ready_count"),rs.getObject("created_at",OffsetDateTime.class)));}
    public void lockStructure(){jdbc.getJdbcTemplate().execute("LOCK TABLE document_folders IN SHARE ROW EXCLUSIVE MODE");}
    public boolean lockForReference(UUID id){return !jdbc.query("SELECT id FROM document_folders WHERE id=:id FOR KEY SHARE",Map.of("id",id),(rs,n)->rs.getObject(1,UUID.class)).isEmpty();}
    public void insert(UUID id,String name,UUID parent){var p=new HashMap<String,Object>();p.put("id",id);p.put("name",name);p.put("parent",parent);jdbc.update("INSERT INTO document_folders(id,name,parent_id) VALUES(:id,:name,:parent)",p);}
    public void rename(UUID id,String name){jdbc.update("UPDATE document_folders SET name=:name WHERE id=:id",Map.of("id",id,"name",name));}
    public void move(UUID id,UUID parent){var p=new HashMap<String,Object>();p.put("id",id);p.put("parent",parent);jdbc.update("UPDATE document_folders SET parent_id=:parent WHERE id=:id",p);}
    public void delete(UUID id){jdbc.update("DELETE FROM document_folders WHERE id=:id",Map.of("id",id));}
}
