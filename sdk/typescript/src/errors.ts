export class MarmotError extends Error {
  constructor(
    readonly status: number,
    message: string,
    options?: { cause?: unknown },
  ) {
    super(message, options);
    this.name = "MarmotError";
  }

  static of(status: number, message: string): MarmotError {
    switch (status) {
      case 400:
        return new InvalidRequestError(message);
      case 401:
        return new UnauthorizedError(message);
      case 404:
        return new NotFoundError(message);
      case 409:
        return new ConflictError(message);
      case 504:
        return new TimedOutError(message);
      default:
        return new MarmotError(status, message);
    }
  }
}

export class InvalidRequestError extends MarmotError {
  constructor(message: string) {
    super(400, message);
    this.name = "InvalidRequestError";
  }
}

export class UnauthorizedError extends MarmotError {
  constructor(message: string) {
    super(401, message);
    this.name = "UnauthorizedError";
  }
}

export class NotFoundError extends MarmotError {
  constructor(message: string) {
    super(404, message);
    this.name = "NotFoundError";
  }
}

export class ConflictError extends MarmotError {
  constructor(message: string) {
    super(409, message);
    this.name = "ConflictError";
  }
}

export class TimedOutError extends MarmotError {
  constructor(message: string) {
    super(504, message);
    this.name = "TimedOutError";
  }
}
