#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

NSString *_Nullable RZPRequestRequiredNonBlankString(id _Nullable payload,
                                                      NSString *field);
NSDictionary<NSString *, id> *_Nullable RZPRequestRequiredDictionary(id _Nullable payload,
                                                                      NSString *field);
BOOL RZPRequestReadOptionalDictionary(
    id _Nullable payload,
    NSString *field,
    NSDictionary<NSString *, id> *_Nullable *_Nullable value);
BOOL RZPRequestHasExactFields(id _Nullable payload, NSSet<NSString *> *fields);

NS_ASSUME_NONNULL_END
