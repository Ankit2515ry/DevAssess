package dev.devassess.todo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/todos")
public class TodoController {

    public record NewTodo(@NotBlank @Size(max = 100) String title) {
    }

    public record Todo(long id, String title, boolean done) {
    }

    private final AtomicLong nextId = new AtomicLong(1);
    private final List<Todo> todos = new CopyOnWriteArrayList<>();

    @GetMapping
    public List<Todo> list() {
        return new ArrayList<>(todos);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Todo create(@Valid @RequestBody NewTodo request) {
        Todo todo = new Todo(nextId.getAndIncrement(), request.title(), false);
        todos.add(todo);
        return todo;
    }
}
