# TODO-17: Reject invalid todo items

Customers complain about empty lines in their todo lists. Our API accepts everything, even a todo without a title.

## What we need

`POST /todos` must check the title:

- The title is required. Missing, empty or only spaces: answer `400 Bad Request`.
- The title has at most 100 characters. Longer: answer `400 Bad Request`.
- A rejected todo must not appear in `GET /todos`.
- Valid todos still work as today: `201 Created` with the new todo.

## Good to know

- Start in `src/main/java/dev/devassess/todo/TodoController.java`.
- Run the visible tests with the button in the tab **Tests**, or with `mvn test`. Some of them fail until you solve the ticket.
- There is no internet in this workspace. The libraries you need are already installed.
