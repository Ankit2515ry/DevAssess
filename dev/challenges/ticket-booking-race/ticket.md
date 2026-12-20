# BOOK-7: The same seat was sold twice

Last Friday, two customers sat down in seat C4. Both had paid. It happens when several people click **Book** at the same moment.

## What we need

`POST /seats/{seat}/bookings` must sell every seat **at most once**, also when many requests arrive together.

- One customer gets `201 Created`. Everybody else gets `409 Conflict`.
- Nobody pays for a seat that they don't get.
- If the payment fails, the answer is `402 Payment Required`, and the seat is free again.
- Customers who book **different** seats must not wait for each other. A payment takes 200 ms.

## Good to know

- Start in `src/main/java/dev/devassess/booking/BookingService.java`.
- The application runs as one process, so you don't need a database.
- Your solution is graded from outside, with real HTTP requests against your running application.
- Run the visible tests with the button in the tab **Tests**, or with `mvn test`.
- There is no internet in this workspace. The libraries you need are already installed.
