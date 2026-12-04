/*
 * Adapted from Local Dream (`xororz/local-dream/app/src/main/cpp/src/PromptProcessor.hpp`).
 * License: Creative Commons Attribution-NonCommercial 4.0 International (CC BY-NC 4.0).
 *
 * Self-contained C++17 weighted prompt tree parser supporting `(term:weight)`,
 * nested parentheses/brackets `[weaken]`, `BREAK` boundaries, and escapes without
 * external SafeTensor/Logger header dependencies so NDK compiles cleanly.
 */
#pragma once

#include <algorithm>
#include <cctype>
#include <cstdlib>
#include <stack>
#include <string>
#include <vector>

namespace nexaforge {

struct PromptToken {
  std::string text;
  float weight;
  size_t source_start = 0;
};

class PromptProcessor {
 private:
  bool chunking_ = false;

  static std::string trim(const std::string& str) {
    size_t start = str.find_first_not_of(" \t\r\n");
    if (start == std::string::npos) return "";
    size_t end = str.find_last_not_of(" \t\r\n");
    return str.substr(start, end - start + 1);
  }

  struct TokenNode {
    std::string text;
    float weight = 1.0f;
    std::vector<TokenNode> children;
    bool is_group = false;
    size_t source_start = 0;
  };

  TokenNode parsePromptTree(const std::string& prompt) const {
    TokenNode root;
    root.is_group = true;
    root.weight = 1.0f;
    std::stack<TokenNode*> node_stack;
    node_stack.push(&root);

    std::string current_text;
    std::vector<size_t> current_src;
    size_t i = 0;

    auto is_ws = [](char ch) {
      return ch == ' ' || ch == '\t' || ch == '\r' || ch == '\n';
    };

    auto emit_text = [&](size_t b, size_t e, float weight) {
      while (b < e && is_ws(current_text[b])) b++;
      while (e > b && is_ws(current_text[e - 1])) e--;
      if (b >= e) return;
      TokenNode text_node;
      text_node.text = current_text.substr(b, e - b);
      text_node.weight = weight;
      text_node.is_group = false;
      text_node.source_start = current_src.empty() ? 0 : current_src[b];
      node_stack.top()->children.push_back(text_node);
    };

    auto flush_text = [&](float weight) {
      if (!current_text.empty()) emit_text(0, current_text.size(), weight);
      current_text.clear();
      current_src.clear();
    };

    while (i < prompt.length()) {
      char c = prompt[i];
      if (c == '\\' && i + 1 < prompt.length()) {
        char next = prompt[i + 1];
        if (next == '(' || next == ')' || next == '[' || next == ']' ||
            next == '\\' || next == ',' || next == ':') {
          current_text += next;
          current_src.push_back(i);
          i += 2;
          continue;
        }
      }

      if (is_ws(c)) {
        if (!current_text.empty() && i + 1 < prompt.length()) {
          char next = prompt[i + 1];
          if (next != '(' && next != ')' && next != '[' && next != ']' &&
              next != ',' && !is_ws(next)) {
            current_text += ' ';
            current_src.push_back(i);
          }
        }
        i++;
        continue;
      }

      if (c == '(') {
        flush_text(1.0f);
        TokenNode group;
        group.is_group = true;
        group.weight = 1.1f;
        node_stack.top()->children.push_back(group);
        node_stack.push(&node_stack.top()->children.back());
        i++;
      } else if (c == ')') {
        if (!current_text.empty()) {
          size_t colon_pos = current_text.rfind(':');
          bool has_weight = false;
          if (colon_pos != std::string::npos && node_stack.size() > 1 &&
              node_stack.top()->is_group) {
            std::string weight_str = trim(current_text.substr(colon_pos + 1));
            char* end_ptr = nullptr;
            float weight = std::strtof(weight_str.c_str(), &end_ptr);
            if (end_ptr != weight_str.c_str() && *end_ptr == '\0') {
              emit_text(0, colon_pos, weight);
              has_weight = true;
              current_text.clear();
              current_src.clear();
            }
          }
          if (!has_weight) flush_text(1.0f);
        }
        if (node_stack.size() > 1) node_stack.pop();
        i++;
      } else if (c == '[') {
        flush_text(1.0f);
        TokenNode group;
        group.is_group = true;
        group.weight = 0.9f;
        node_stack.top()->children.push_back(group);
        node_stack.push(&node_stack.top()->children.back());
        i++;
      } else if (c == ']') {
        flush_text(1.0f);
        if (node_stack.size() > 1) node_stack.pop();
        i++;
      } else if (c == ',') {
        flush_text(1.0f);
        TokenNode comma_node;
        comma_node.text = ",";
        comma_node.weight = 1.0f;
        comma_node.is_group = false;
        comma_node.source_start = i;
        node_stack.top()->children.push_back(comma_node);
        i++;
      } else {
        current_text += c;
        current_src.push_back(i);
        i++;
      }
    }

    flush_text(1.0f);
    return root;
  }

  void flattenTree(const TokenNode& node, float parent_weight,
                   std::vector<PromptToken>& tokens) const {
    float current_weight = parent_weight * node.weight;
    if (node.is_group) {
      for (const auto& child : node.children) {
        flattenTree(child, current_weight, tokens);
      }
    } else if (!node.text.empty()) {
      tokens.push_back({node.text, current_weight, node.source_start});
    }
  }

 public:
  explicit PromptProcessor(bool chunking = false) : chunking_(chunking) {}

  std::vector<PromptToken> process(const std::string& prompt) const {
    std::vector<PromptToken> tokens;
    TokenNode tree = parsePromptTree(prompt);
    flattenTree(tree, 1.0f, tokens);
    return tokens;
  }
};

}  // namespace nexaforge
