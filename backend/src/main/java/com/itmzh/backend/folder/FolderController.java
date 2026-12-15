package com.itmzh.backend.folder;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import jakarta.validation.Valid;
import java.util.*;
import static com.itmzh.backend.folder.FolderData.*;
@RestController
@RequestMapping("/api/folders")
public class FolderController {
    private final FolderService service;
    public FolderController(FolderService service){this.service=service;}
    @GetMapping public List<FolderView> list(){return service.list();}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public FolderView create(@Valid @RequestBody CreateFolder body){return service.create(body);}
    @PatchMapping("/{id}") public FolderView rename(@PathVariable UUID id,@Valid @RequestBody RenameFolder body){return service.rename(id,body.name());}
    @PostMapping("/{id}/move") public FolderView move(@PathVariable UUID id,@RequestBody MoveFolder body){return service.move(id,body.parentId());}
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT) public void delete(@PathVariable UUID id){service.delete(id);}
}
