package com.itmzh.backend.folder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import com.itmzh.backend.document.DocumentError;
import java.util.*;
import static com.itmzh.backend.folder.FolderData.*;
@Service
public class FolderService {
    private final FolderRepository repository;
    public FolderService(FolderRepository repository){this.repository=repository;}
    public List<FolderView> list(){return repository.list();}
    @Transactional public FolderView create(CreateFolder request){
        repository.lockStructure();var all=repository.list();
        if(request.parentId()!=null)require(all,request.parentId());
        if(depth(all,request.parentId())>=8)throw error("FOLDER_DEPTH_LIMIT","文件夹最多支持8层");
        UUID id=UUID.randomUUID();
        try{repository.insert(id,name(request.name()),request.parentId());}catch(DataIntegrityViolationException e){throw conflict();}
        return require(repository.list(),id);
    }
    @Transactional public FolderView rename(UUID id,String name){
        repository.lockStructure();require(repository.list(),id);
        try{repository.rename(id,name(name));}catch(DataIntegrityViolationException e){throw conflict();}
        return require(repository.list(),id);
    }
    @Transactional public FolderView move(UUID id,UUID parent){
        repository.lockStructure();var all=repository.list();require(all,id);
        if(parent!=null)require(all,parent);
        Set<UUID> subtree=new HashSet<>();subtree.add(id);
        boolean changed;
        do{changed=false;for(var f:all)if(subtree.contains(f.parentId()))changed|=subtree.add(f.id());}while(changed);
        if(subtree.contains(parent))throw error("FOLDER_CYCLE","不能将文件夹移动到自身或子文件夹中");
        int height=1,base=depth(all,id);
        for(var f:all)if(subtree.contains(f.id()))height=Math.max(height,depth(all,f.id())-base+1);
        if(depth(all,parent)+height>8)throw error("FOLDER_DEPTH_LIMIT","移动后文件夹会超过8层");
        try{repository.move(id,parent);}catch(DataIntegrityViolationException e){throw conflict();}
        return require(repository.list(),id);
    }
    @Transactional public void delete(UUID id){
        repository.lockStructure();var all=repository.list();require(all,id);
        if(all.stream().anyMatch(f->id.equals(f.parentId())))throw new DocumentError(HttpStatus.CONFLICT,"FOLDER_HAS_CHILDREN","请先移动或删除子文件夹");
        repository.delete(id); // FK sets document.folder_id to NULL; files/chunks stay intact.
    }
    private String name(String value){
        if(value==null)throw error("INVALID_FOLDER_NAME","请输入文件夹名称");
        String name=value.strip();
        if(name.isEmpty()||name.length()>80||name.equals(".")||name.equals("..")||name.contains("/")||name.contains("\\")||name.chars().anyMatch(Character::isISOControl))
            throw error("INVALID_FOLDER_NAME","文件夹名称需为1至80个字符，不能包含斜杠或控制字符");
        return name;
    }
    private FolderView require(List<FolderView> all,UUID id){return all.stream().filter(f->f.id().equals(id)).findFirst().orElseThrow(()->new DocumentError(HttpStatus.NOT_FOUND,"FOLDER_NOT_FOUND","文件夹不存在"));}
    private int depth(List<FolderView> all,UUID id){int depth=0;var seen=new HashSet<UUID>();while(id!=null){if(!seen.add(id))throw new IllegalStateException("文件夹结构不合法");id=require(all,id).parentId();depth++;}return depth;}
    private DocumentError conflict(){return new DocumentError(HttpStatus.CONFLICT,"FOLDER_NAME_EXISTS","该位置已有同名文件夹，请使用其他名称");}
    private DocumentError error(String code,String message){return new DocumentError(HttpStatus.BAD_REQUEST,code,message);}
}
