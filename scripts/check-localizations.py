#!/usr/bin/env python3
"""Check Android keys, plural forms, escaping and Java Formatter arguments.

Usage: python3 scripts/check-localizations.py [--root REPOSITORY]
Uses only the Python standard library; does not invoke Gradle or modify files.
All XML resources are inspected, including strings/plurals in other filenames.
Each source set is checked separately so flavor overrides cannot silently fall back.
"""
from __future__ import annotations

import argparse
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

LANGUAGES = ('en', 'ko', 'ja', 'de', 'es')
REQUIRED_FORMS = {language: {'other'} if language in ('ko', 'ja') else {'one', 'other'}
                  for language in LANGUAGES}
QUANTITIES = {'zero', 'one', 'two', 'few', 'many', 'other'}
FORMAT = re.compile(r'%(?:(\d+)\$)?([-#+ 0,(<]*)(\d+)?(?:\.(\d+))?([tT][HIklMSLNpzZsQBbhAaCYyjmdeRTrDFc]|[bBhHsScCdoxXeEfgGaA%n])')


@dataclass
class Resource:
    path: Path
    kind: str
    translatable: bool
    formatted: bool
    items: dict[str, str]


def format_contract(text: str) -> Counter:
    """Argument indexes and exact conversions; reordering is permitted."""
    text = text.replace('\\$', '$')
    arguments = []
    position = 0
    implicit = 0
    previous = None
    while (start := text.find('%', position)) != -1:
        match = FORMAT.match(text, start)
        if match is None:
            raise ValueError(f'invalid format near {text[start:start + 16]!r}')
        index, flags, width, precision, conversion = match.groups()
        position = match.end()
        if conversion in ('%', 'n'):
            if index or '<' in flags or precision or (conversion == 'n' and (flags or width)):
                raise ValueError('invalid format for a literal percent/newline')
            continue
        if index and '<' in flags:
            raise ValueError('format combines explicit and relative argument indexes')
        if '<' in flags:
            if previous is None:
                raise ValueError('format reuses an argument before its first occurrence')
            argument = previous
        elif index:
            argument = int(index)
            if argument == 0:
                raise ValueError('format argument indexes start at 1')
        else:
            implicit += 1
            argument = implicit
        previous = argument
        arguments.append((argument, conversion, bool(index) or '<' in flags))
    if len(arguments) > 1 and any(not explicit for _, _, explicit in arguments):
        raise ValueError('multiple format arguments need explicit indexes')
    return Counter((argument, conversion) for argument, conversion, _ in arguments)


def read_resources(directory: Path, errors: list[str]) -> dict[str, Resource]:
    result = {}
    for path in sorted(directory.glob('*.xml')):
        try:
            tree = ET.parse(path).getroot()
        except (ET.ParseError, OSError) as error:
            errors.append(f'{path}: XML: {error}')
            continue
        if tree.tag != 'resources':
            errors.append(f'{path}: expected resources root')
            continue
        for element in tree:
            kind = element.tag
            if kind == 'item' and element.get('type') == 'string':
                kind = 'string'
            if kind not in ('string', 'plurals'):
                continue
            name = element.get('name')
            if not name:
                errors.append(f'{path}: resource missing name')
                continue
            if name in result:
                errors.append(f'{path}: duplicate resource key {name}')
            for attribute in ('translatable', 'formatted'):
                if element.get(attribute, 'true') not in ('true', 'false'):
                    errors.append(f'{path}: {name}: invalid {attribute}')
            resource = Resource(path, kind, element.get('translatable') != 'false',
                                element.get('formatted') != 'false', {})
            if kind == 'string':
                resource.items['string'] = ''.join(element.itertext())
            else:
                for item in element:
                    quantity = item.get('quantity', '')
                    if item.tag != 'item' or quantity not in QUANTITIES or quantity in resource.items:
                        errors.append(f'{path}: {name}: invalid or duplicate plural quantity {quantity!r}')
                    resource.items[quantity] = ''.join(item.itertext())
            for quantity, value in resource.items.items():
                label = f'{path}: {name}[{quantity}]'
                if resource.translatable and not value.strip():
                    errors.append(f'{label}: empty translation')
                # Android permits unescaped apostrophes only within double-quoted text.
                quoted = False
                offset = 0
                while offset < len(value):
                    char = value[offset]
                    if char == '\\':
                        offset += 1
                        if offset >= len(value) or value[offset] not in "ntr\\\"'@?u$":
                            errors.append(f'{label}: invalid Android escape')
                        elif value[offset] == 'u':
                            if not re.fullmatch(r'[0-9a-fA-F]{4}', value[offset + 1:offset + 5]):
                                errors.append(f'{label}: invalid Android Unicode escape')
                            offset += 4
                    elif char == '"':
                        quoted = not quoted
                    elif char == "'" and not quoted:
                        errors.append(f'{label}: unescaped Android apostrophe')
                    offset += 1
                if quoted:
                    errors.append(f'{label}: unbalanced Android quote')
                if resource.formatted:
                    try:
                        format_contract(value)
                    except ValueError as error:
                        errors.append(f'{label}: {error}')
            result[name] = resource
    return result


def locale_and_qualifiers(name: str) -> tuple[str, str]:
    tokens = name.split('-')[1:]
    for index, token in enumerate(tokens):
        if re.fullmatch(r'[a-z]{2,3}', token):
            return token, '-'.join(tokens[:index] + tokens[index + 1:])
        if token.startswith('b+'):
            return token.split('+')[1], '-'.join(tokens[:index] + tokens[index + 1:])
    return 'en', '-'.join(tokens)


def resolved_resource(resource: Resource, resources: dict[str, Resource], seen=()) -> Resource:
    value = resource.items.get('string', '').strip()
    match = re.fullmatch(r'@string/([a-zA-Z0-9_]+)', value)
    if not match:
        return resource
    name = match.group(1)
    if name in seen:
        raise ValueError(f'cyclic string alias: {name}')
    target = resources.get(name)
    if target is None or target.kind != 'string':
        raise ValueError(f'broken string alias: {name}')
    return resolved_resource(target, resources, (*seen, name))


def compare(base: dict[str, Resource], translated: dict[str, Resource], language: str,
            label: str, errors: list[str], complete: bool):
    if complete:
        for name, resource in base.items():
            if resource.translatable and name not in translated:
                errors.append(f'{label}: missing key {name}')
    for name, resource in translated.items():
        original = base.get(name)
        if original is None:
            errors.append(f'{resource.path}: extra key {name}, absent from default values')
            continue
        if not original.translatable:
            errors.append(f'{resource.path}: {name}: translatable=false resource must not be localized')
            continue
        if not resource.translatable:
            errors.append(f'{resource.path}: {name}: translated resource cannot set translatable=false')
        if original.kind != resource.kind:
            errors.append(f'{resource.path}: {name}: resource type differs from default')
            continue
        if original.formatted != resource.formatted:
            errors.append(f'{resource.path}: {name}: formatted attribute differs from default')
        if resource.kind == 'plurals':
            missing = REQUIRED_FORMS.get(language, {'other'}) - resource.items.keys()
            if missing:
                errors.append(f'{resource.path}: {name}: missing plural forms {sorted(missing)}')
        if original.formatted and resource.formatted:
            try:
                resolved_original = resolved_resource(original, base)
                resolved_translation = resolved_resource(resource, {**base, **translated})
                if resolved_original.formatted != resolved_translation.formatted:
                    errors.append(f'{resource.path}: {name}: resolved alias formatted attribute differs from default')
                if not resolved_original.formatted or not resolved_translation.formatted:
                    continue
                original_items = resolved_original.items
                actual_items = resolved_translation.items
                expected = format_contract(original_items.get('other', original_items.get('string', '')))
                for quantity, value in actual_items.items():
                    actual = format_contract(value)
                    if actual != expected:
                        errors.append(f'{resource.path}: {name}[{quantity}]: format arguments {dict(actual)} != {dict(expected)}')
            except ValueError as error:
                errors.append(f'{resource.path}: {name}: {error}')


def validate(root: Path) -> list[str]:
    errors = []
    res_directories = sorted({path.parent for path in root.rglob('values')
                              if path.is_dir() and path.parent.name == 'res'
                              and not any(part in ('.git', '.gradle', 'build') for part in path.relative_to(root).parts)})
    if not res_directories:
        return [f'{root}: no Android values resources found']
    for res in res_directories:
        directories = {path.name: read_resources(path, errors) for path in sorted(res.glob('values*')) if path.is_dir()}
        base = directories['values']
        for name, resource in base.items():
            if resource.kind == 'plurals' and resource.translatable:
                missing = REQUIRED_FORMS['en'] - resource.items.keys()
                if missing:
                    errors.append(f'{resource.path}: {name}: missing default English plural forms {sorted(missing)}')
                if resource.formatted and 'other' in resource.items:
                    try:
                        expected = format_contract(resource.items['other'])
                        for quantity, text in resource.items.items():
                            if format_contract(text) != expected:
                                errors.append(f'{resource.path}: {name}[{quantity}]: format differs from other')
                    except ValueError:
                        pass
        if not base:
            continue
        for language in LANGUAGES[1:]:
            name = f'values-{language}'
            if any(resource.translatable for resource in base.values()):
                compare(base, directories.get(name, {}), language, str(res / name), errors, complete=True)
        for name, resources in directories.items():
            if name == 'values' or name in {f'values-{lang}' for lang in LANGUAGES[1:]}:
                continue
            language, qualifiers = locale_and_qualifiers(name)
            effective_base = dict(base)
            if language != 'en' and qualifiers:
                effective_base.update(directories.get(f'values-{qualifiers}', {}))
            compare(effective_base, resources, language, str(res / name), errors, complete=False)
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=Path(__file__).resolve().parents[1])
    args = parser.parse_args()
    errors = validate(args.root.resolve())
    for error in errors:
        print(error, file=sys.stderr)
    if errors:
        print(f'Localization validation failed: {len(errors)} error(s).', file=sys.stderr)
        return 1
    print('Localization validation passed: en (default), ko, ja, de, es; keys, plural forms, XML/Android escaping and format arguments.')
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
