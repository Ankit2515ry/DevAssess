import json

from django.http import HttpResponseNotAllowed, JsonResponse

from library.models import Book


def book_to_json(book):
    return {
        "id": book.id,
        "title": book.title,
        "copies": book.copies,
        "available": book.copies,
    }


def read_json(request):
    """The JSON object in the body of the request. Anything else counts as an empty object."""
    try:
        data = json.loads(request.body)
    except ValueError:
        return {}
    return data if isinstance(data, dict) else {}


def problem(status, message):
    return JsonResponse({"error": message}, status=status)


def books(request):
    if request.method == "GET":
        return JsonResponse([book_to_json(b) for b in Book.objects.order_by("id")], safe=False)
    if request.method == "POST":
        data = read_json(request)
        title = data.get("title")
        copies = data.get("copies", 1)
        if not isinstance(title, str) or not title.strip():
            return problem(400, "The title is required")
        if type(copies) is not int or copies < 1:
            return problem(400, "There must be at least one copy")
        book = Book.objects.create(title=title.strip(), copies=copies)
        return JsonResponse(book_to_json(book), status=201)
    return HttpResponseNotAllowed(["GET", "POST"])
