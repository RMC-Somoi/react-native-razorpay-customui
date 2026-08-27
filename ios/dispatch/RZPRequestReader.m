#import "RZPRequestReader.h"

static NSDictionary<NSString *, id> *_Nullable RZPRequestDictionary(id payload)
{
  return [payload isKindOfClass:[NSDictionary class]] ? payload : nil;
}

NSString *_Nullable RZPRequestRequiredNonBlankString(id payload, NSString *field)
{
  NSDictionary *dictionary = RZPRequestDictionary(payload);
  id value = dictionary[field];
  if (![value isKindOfClass:[NSString class]]) {
    return nil;
  }
  NSString *string = value;
  return [string stringByTrimmingCharactersInSet:NSCharacterSet.whitespaceAndNewlineCharacterSet]
                     .length > 0
      ? string
      : nil;
}

NSDictionary<NSString *, id> *_Nullable RZPRequestRequiredDictionary(id payload,
                                                                      NSString *field)
{
  NSDictionary *dictionary = RZPRequestDictionary(payload);
  id value = dictionary[field];
  return [value isKindOfClass:[NSDictionary class]] ? value : nil;
}

BOOL RZPRequestReadOptionalDictionary(
    id payload,
    NSString *field,
    NSDictionary<NSString *, id> *_Nullable *_Nullable value)
{
  if (value != nil) {
    *value = nil;
  }
  NSDictionary *dictionary = RZPRequestDictionary(payload);
  if (dictionary == nil) {
    return NO;
  }
  id candidate = dictionary[field];
  if (candidate == nil) {
    return YES;
  }
  if (![candidate isKindOfClass:[NSDictionary class]]) {
    return NO;
  }
  if (value != nil) {
    *value = candidate;
  }
  return YES;
}

BOOL RZPRequestHasExactFields(id payload, NSSet<NSString *> *fields)
{
  NSDictionary *dictionary = RZPRequestDictionary(payload);
  if (dictionary == nil || dictionary.count != fields.count) {
    return NO;
  }
  for (id key in dictionary) {
    if (![key isKindOfClass:[NSString class]] || ![fields containsObject:key]) {
      return NO;
    }
  }
  return YES;
}
