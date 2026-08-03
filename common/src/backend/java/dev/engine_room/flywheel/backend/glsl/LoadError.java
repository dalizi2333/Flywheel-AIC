package dev.engine_room.flywheel.backend.glsl;

import java.io.FileNotFoundException;
import java.io.IOException;

import dev.engine_room.flywheel.backend.glsl.error.ErrorBuilder;
import net.minecraft.resources.Identifier;

sealed public interface LoadError {
	ErrorBuilder generateMessage();

	record IOError(Identifier location, IOException exception) implements LoadError {
		@Override
		public ErrorBuilder generateMessage() {
			if (exception instanceof FileNotFoundException) {
				return ErrorBuilder.create()
						.error("\"" + location + "\" was not found");
			} else {
				return ErrorBuilder.create()
						.error("could not load \"" + location + "\" due to an IO error")
						.note(exception.toString());
			}
		}
	}

	record ResourceError(Identifier location) implements LoadError {
		@Override
		public ErrorBuilder generateMessage() {
			return ErrorBuilder.create()
					.error("\"" + location + "\" was not found");
		}
	}

	record PreprocessError(Identifier location, RuntimeException exception) implements LoadError {
		@Override
		public ErrorBuilder generateMessage() {
			return ErrorBuilder.create()
					.error("could not preprocess \"" + location + "\"")
					.note(exception.getMessage());
		}
	}
}