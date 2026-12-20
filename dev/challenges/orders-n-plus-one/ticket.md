# SHOP-42: The order list is slow

With 20 orders, the page opens at once. With 2,000 orders, it takes many seconds. The database team sees thousands of small queries for one request.

## What we need

`GET /orders` must need the **same small number of SQL statements** (at most 3), however many orders exist.

- The answer stays the same: the newest order first, every order once, with customer, number of pieces and products.
- Orders without items stay in the list.

## Good to know

- Start in `src/main/java/dev/devassess/orders/OrderRepository.java`.
- To see the statements, add `spring.jpa.show-sql=true` to `src/main/resources/application.properties`.
- Run the visible tests with the button in the tab **Tests**, or with `mvn test`.
- There is no internet in this workspace. The libraries you need are already installed.
