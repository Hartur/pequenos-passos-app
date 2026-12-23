// @vitest-environment jsdom
import { render } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import { CategoryIcon } from "./CategoryIcon";

// As in the real CSS module, "other" has no class of its own.
vi.mock("./CategoryIcon.module.css", () => ({ default: { icon: "icon", reading: "reading" } }));

describe("CategoryIcon", () => {
  it("never renders an undefined class for a category without its own style", () => {
    const { container } = render(<CategoryIcon category={null} />);

    expect(container.firstElementChild?.className).toBe("icon");
    expect(render(<CategoryIcon category="Leitura" />).container.firstElementChild?.className).toBe("icon reading");
  });
});
